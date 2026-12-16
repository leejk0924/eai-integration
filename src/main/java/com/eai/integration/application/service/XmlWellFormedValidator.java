package com.eai.integration.application.service;

import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.springframework.stereotype.Component;

@Component
public class XmlWellFormedValidator {

    private static final char BOM = (char) 0xFEFF;
    private static final String WRAPPER = "BATCH";
    private static final Pattern DECLARATION_START = Pattern.compile("^<\\?xml(?=[\\s?])");
    private static final Pattern DECLARATION = Pattern.compile(
            "^<\\?xml\\s+version\\s*=\\s*(\"1\\.[0-9]+\"|'1\\.[0-9]+')"
                    + "(\\s+encoding\\s*=\\s*(\"[Uu][Tt][Ff]-8\"|'[Uu][Tt][Ff]-8'))?"
                    + "(\\s+standalone\\s*=\\s*(\"(yes|no)\"|'(yes|no)'))?\\s*\\?>");

    public boolean isWellFormed(byte[] content) {
        String text = decode(content);
        if (text == null) {
            return false;
        }
        if (!text.isEmpty() && text.charAt(0) == BOM) {
            text = text.substring(1);
        }
        String body = stripDeclaration(text);
        if (body == null) {
            return false;
        }
        return hasOnlyElements(body);
    }

    private String decode(byte[] content) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private String stripDeclaration(String text) {
        if (!DECLARATION_START.matcher(text).find()) {
            return text;
        }
        var matcher = DECLARATION.matcher(text);
        return matcher.find() ? text.substring(matcher.end()) : null;
    }

    private boolean hasOnlyElements(String body) {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        XMLStreamReader reader = null;
        try {
            reader = factory.createXMLStreamReader(new StringReader("<" + WRAPPER + ">" + body + "</" + WRAPPER + ">"));
            int depth = 0;
            boolean hasElement = false;
            while (reader.hasNext()) {
                switch (reader.next()) {
                    case XMLStreamConstants.START_ELEMENT -> {
                        depth++;
                        hasElement |= depth > 1;
                    }
                    case XMLStreamConstants.END_ELEMENT -> depth--;
                    case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.ENTITY_REFERENCE -> {
                        if (depth == 1 && !reader.getText().isBlank()) {
                            return false;
                        }
                    }
                    default -> {
                    }
                }
            }
            return hasElement;
        } catch (XMLStreamException e) {
            return false;
        } finally {
            closeQuietly(reader);
        }
    }

    private void closeQuietly(XMLStreamReader reader) {
        if (reader == null) {
            return;
        }
        try {
            reader.close();
        } catch (XMLStreamException ignored) {
        }
    }
}
