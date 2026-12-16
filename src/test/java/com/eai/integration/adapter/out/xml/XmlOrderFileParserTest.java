package com.eai.integration.adapter.out.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.out.OrderFileParseException;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderItem;
import com.eai.integration.domain.ParsedOrderFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class XmlOrderFileParserTest {

    @TempDir
    Path dir;

    final XmlOrderFileParser parser = new XmlOrderFileParser();

    private ParsedOrderFile parse(String xml) throws Exception {
        Path file = dir.resolve("order.xml");
        Files.write(file, xml.getBytes(StandardCharsets.UTF_8));
        return parser.parse(file);
    }

    @Test
    void 루트_없는_XML에서_HEADER와_ITEM을_추출한다() throws Exception {
        ParsedOrderFile result = parse("""
                <HEADER>
                    <USER_ID>USER01</USER_ID>
                    <NAME>김철수</NAME>
                    <ADDRESS>서울특별시 강남구</ADDRESS>
                </HEADER>
                <ITEM>
                    <USER_ID>USER01</USER_ID>
                    <ITEM_ID>ITEM01</ITEM_ID>
                    <ITEM_NAME>선글라스</ITEM_NAME>
                    <PRICE>95000</PRICE>
                </ITEM>
                <ITEM>
                    <USER_ID>USER09</USER_ID>
                    <ITEM_ID>ITEM02</ITEM_ID>
                    <ITEM_NAME>청바지</ITEM_NAME>
                    <PRICE>33000</PRICE>
                </ITEM>
                """);

        assertThat(result.headers()).containsExactly(new OrderHeader("USER01", "김철수", "서울특별시 강남구"));
        assertThat(result.items()).containsExactly(
                new OrderItem("USER01", "ITEM01", "선글라스", "95000"),
                new OrderItem("USER09", "ITEM02", "청바지", "33000"));
    }

    @Test
    void 필드가_없거나_비어_있으면_null이다() throws Exception {
        ParsedOrderFile result = parse("<ITEM><USER_ID>U1</USER_ID><ITEM_ID> </ITEM_ID><PRICE>10</PRICE></ITEM>");

        assertThat(result.items()).containsExactly(new OrderItem("U1", null, null, "10"));
    }

    @Test
    void 필드_안에_자식_요소가_있으면_값을_무효로_본다() throws Exception {
        ParsedOrderFile result = parse("<ITEM><USER_ID>U1</USER_ID><PRICE>1<x>오류</x>2</PRICE></ITEM>");

        assertThat(result.items()).containsExactly(new OrderItem("U1", null, null, null));
    }

    @Test
    void XML_선언과_BOM이_있어도_파싱한다() throws Exception {
        ParsedOrderFile result = parse((char) 0xFEFF + "<?xml version=\"1.0\" encoding=\"UTF-8\"?><HEADER><USER_ID>U1</USER_ID></HEADER>");

        assertThat(result.headers()).containsExactly(new OrderHeader("U1", null, null));
    }

    @Test
    void 깨진_XML은_파싱_예외를_던진다() {
        assertThatThrownBy(() -> parse("<ITEM><USER_ID>U1</ITEM>")).isInstanceOf(OrderFileParseException.class);
    }

    @Test
    void 외부_엔티티를_읽지_않는다() throws Exception {
        Path secret = dir.resolve("secret.txt");
        Files.writeString(secret, "비밀");

        assertThatThrownBy(() -> parse("<!DOCTYPE x [<!ENTITY e SYSTEM \"" + secret.toUri() + "\">]><ITEM><USER_ID>&e;</USER_ID></ITEM>"))
                .isInstanceOf(OrderFileParseException.class);
    }
}
