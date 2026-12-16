package com.eai.integration.receive;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.springframework.stereotype.Component;

@Component
public class XmlWellFormedValidator {

    private static final Pattern XML_DECLARATION = Pattern.compile("^\\s*<\\?xml[^>]*\\?>");

    private final XMLInputFactory factory = XMLInputFactory.newFactory();

    public XmlWellFormedValidator() {
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    }

    public boolean isWellFormed(byte[] content) {
        String body = XML_DECLARATION.matcher(new String(content, StandardCharsets.UTF_8)).replaceFirst("");
        if (body.isBlank()) {
            return false;
        }
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(new StringReader("<BATCH>" + body + "</BATCH>"));
            while (reader.hasNext()) {
                reader.next();
            }
            reader.close();
            return true;
        } catch (XMLStreamException e) {
            return false;
        }
    }
}
