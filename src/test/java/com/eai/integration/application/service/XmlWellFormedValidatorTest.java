package com.eai.integration.application.service;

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
    void 일반_문자열과_요소_없는_본문은_거부한다() {
        assertThat(check("hello")).isFalse();
        assertThat(check("<!-- 주석만 -->")).isFalse();
        assertThat(check("<ITEM/>text")).isFalse();
        assertThat(check("text<ITEM/>")).isFalse();
        assertThat(check("<![CDATA[text]]>")).isFalse();
    }

    @Test
    void 래퍼를_닫고_여는_본문은_거부한다() {
        assertThat(check("</BATCH><ITEM/><BATCH>")).isFalse();
    }

    @Test
    void 잘못된_UTF8_바이트는_거부한다() {
        assertThat(validator.isWellFormed(new byte[] {'<', 'A', '>', (byte) 0xC3, (byte) 0x28, '<', '/', 'A', '>'})).isFalse();
    }

    @Test
    void 잘못된_XML_선언은_거부한다() {
        assertThat(check("<?xml garbage?><ITEM/>")).isFalse();
        assertThat(check("<?xml version=\"1.0\" encoding=\"EUC-KR\"?><ITEM/>")).isFalse();
        assertThat(check(" <?xml version=\"1.0\"?><ITEM/>")).isFalse();
    }

    @Test
    void UTF8_BOM과_선언이_함께_있어도_정상이다() {
        byte[] body = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><ITEM/>".getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[body.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(body, 0, withBom, 3, body.length);

        assertThat(validator.isWellFormed(withBom)).isTrue();
    }

    @Test
    void 동시에_검증해도_안전하다() throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            var results = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i = 0; i < 200; i++) {
                results.add(pool.submit(() -> check("<ITEM><ITEM_ID>I1</ITEM_ID></ITEM>")));
            }
            for (var result : results) {
                assertThat(result.get()).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void DTD는_거부한다() {
        assertThat(check("<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><ITEM>&x;</ITEM>")).isFalse();
    }
}
