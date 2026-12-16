package com.eai.integration.receive;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class XmlWellFormedValidatorTest {

    private final XmlWellFormedValidator validator = new XmlWellFormedValidator();

    private boolean check(String xml) {
        return validator.isWellFormed(xml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void 루트가_여러_개인_샘플_형식도_정상이다() {
        assertThat(check("<HEADER><USER_ID>U1</USER_ID></HEADER>\n<ITEM><ITEM_ID>I1</ITEM_ID></ITEM>")).isTrue();
    }

    @Test
    void XML_선언이_있어도_정상이다() {
        assertThat(check("<?xml version=\"1.0\" encoding=\"UTF-8\"?><ITEM><ITEM_ID>I1</ITEM_ID></ITEM>")).isTrue();
    }

    @Test
    void 닫히지_않은_태그는_거부한다() {
        assertThat(check("<ITEM><ITEM_ID>I1</ITEM></ITEM>")).isFalse();
        assertThat(check("<ITEM><ITEM_ID>I1</ITEM_ID>")).isFalse();
    }

    @Test
    void 빈_본문과_XML이_아닌_본문은_거부한다() {
        assertThat(check("")).isFalse();
        assertThat(check("  ")).isFalse();
        assertThat(check("<<<")).isFalse();
    }

    @Test
    void DTD는_거부한다() {
        assertThat(check("<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><ITEM>&x;</ITEM>")).isFalse();
    }
}
