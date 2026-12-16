package com.eai.integration.adapter.out.xml;

import com.eai.integration.application.port.out.OrderFileParseException;
import com.eai.integration.application.port.out.OrderFileParser;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderItem;
import com.eai.integration.domain.ParsedOrderFile;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.springframework.stereotype.Component;

@Component
public class XmlOrderFileParser implements OrderFileParser {

    private static final char BOM = (char) 0xFEFF;
    private static final String ROOT = "BATCH";
    private static final String HEADER = "HEADER";
    private static final String ITEM = "ITEM";
    private static final Pattern DECLARATION = Pattern.compile("^<\\?xml\\s[^>]*\\?>");

    @Override
    public ParsedOrderFile parse(Path file) {
        String body = strip(read(file));
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        XMLStreamReader reader = null;
        try {
            reader = factory.createXMLStreamReader(new StringReader("<" + ROOT + ">" + body + "</" + ROOT + ">"));
            return read(reader);
        } catch (XMLStreamException e) {
            throw new OrderFileParseException("XML 파싱 실패: " + file.getFileName(), e);
        } finally {
            close(reader);
        }
    }

    private ParsedOrderFile read(XMLStreamReader reader) throws XMLStreamException {
        List<OrderHeader> headers = new ArrayList<>();
        List<OrderItem> items = new ArrayList<>();
        while (reader.hasNext()) {
            if (reader.next() != XMLStreamConstants.START_ELEMENT) {
                continue;
            }
            String name = reader.getLocalName();
            if (HEADER.equals(name)) {
                Map<String, String> fields = fields(reader);
                headers.add(new OrderHeader(fields.get("USER_ID"), fields.get("NAME"), fields.get("ADDRESS")));
            } else if (ITEM.equals(name)) {
                Map<String, String> fields = fields(reader);
                items.add(new OrderItem(fields.get("USER_ID"), fields.get("ITEM_ID"), fields.get("ITEM_NAME"), fields.get("PRICE")));
            }
        }
        return new ParsedOrderFile(headers, items);
    }

    private Map<String, String> fields(XMLStreamReader reader) throws XMLStreamException {
        Map<String, String> fields = new HashMap<>();
        int depth = 1;
        String current = null;
        boolean nested = false;
        StringBuilder text = new StringBuilder();
        while (depth > 0) {
            switch (reader.next()) {
                case XMLStreamConstants.START_ELEMENT -> {
                    depth++;
                    if (depth == 2) {
                        current = reader.getLocalName();
                        text.setLength(0);
                        nested = false;
                    } else if (depth > 2) {
                        nested = true;
                    }
                }
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> {
                    if (depth == 2) {
                        text.append(reader.getText());
                    }
                }
                case XMLStreamConstants.END_ELEMENT -> {
                    if (depth == 2 && current != null) {
                        String value = text.toString().strip();
                        fields.put(current, nested || value.isEmpty() ? null : value);
                        current = null;
                    }
                    depth--;
                }
                default -> {
                }
            }
        }
        return fields;
    }

    private String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String strip(String text) {
        String body = !text.isEmpty() && text.charAt(0) == BOM ? text.substring(1) : text;
        return DECLARATION.matcher(body).replaceFirst("");
    }

    private void close(XMLStreamReader reader) {
        if (reader == null) {
            return;
        }
        try {
            reader.close();
        } catch (XMLStreamException ignored) {
        }
    }
}
