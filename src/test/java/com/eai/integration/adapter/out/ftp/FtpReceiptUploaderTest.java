package com.eai.integration.adapter.out.ftp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.out.ReceiptUploadException;
import com.eai.integration.application.port.out.ReceiptUploader.UploadResult;
import com.eai.integration.config.FtpProperties;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.Receipt;
import com.eai.integration.support.FtpTestServer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FtpReceiptUploaderTest {

    @TempDir
    Path home;

    FtpTestServer server;
    FtpReceiptUploader uploader;

    final Receipt receipt = Receipt.of("홍길동",
            new Order("A001", "USER01", "ITEM45", "김철수", "서울특별시 강남구", "선글라스", "95000", OrderStatus.RECEIVED));

    @BeforeEach
    void startServer() throws Exception {
        server = new FtpTestServer(home);
        server.start();
        uploader = new FtpReceiptUploader(new FtpProperties("localhost", server.port(), "accounting", "accounting", "/"));
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    @Test
    void 새_영수증은_업로드하고_한글_파일명과_UTF8_내용을_보존한다() throws Exception {
        UploadResult result = uploader.upload(receipt);

        assertThat(result).isEqualTo(UploadResult.UPLOADED);
        assertThat(Files.readString(home.resolve("홍길동_A001.txt"), StandardCharsets.UTF_8)).isEqualTo(receipt.content());
    }

    @Test
    void 같은_파일이_있으면_저장_명령_없이_이미_있음으로_돌려준다() throws Exception {
        Files.writeString(home.resolve("홍길동_A001.txt"), receipt.content(), StandardCharsets.UTF_8);

        UploadResult result = uploader.upload(receipt);

        assertThat(result).isEqualTo(UploadResult.ALREADY_EXISTS);
        assertThat(server.storCount()).isZero();
    }

    @Test
    void 같은_이름이지만_크기가_다른_파일이_있으면_저장_명령_없이_실패한다() throws Exception {
        Files.writeString(home.resolve("홍길동_A001.txt"), "일부만", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> uploader.upload(receipt)).isInstanceOf(ReceiptUploadException.class);
        assertThat(server.storCount()).isZero();
        assertThat(Files.readString(home.resolve("홍길동_A001.txt"), StandardCharsets.UTF_8)).isEqualTo("일부만");
    }

    @Test
    void 같은_이름의_디렉터리가_있으면_크기를_알_수_없어_저장_명령_없이_실패한다() throws Exception {
        Files.createDirectory(home.resolve("홍길동_A001.txt"));

        assertThatThrownBy(() -> uploader.upload(receipt)).isInstanceOf(ReceiptUploadException.class);
        assertThat(server.storCount()).isZero();
    }

    @Test
    void 이미_올린_영수증을_다시_올려도_저장은_한_번만_일어난다() throws Exception {
        UploadResult first = uploader.upload(receipt);
        UploadResult retried = uploader.upload(receipt);

        assertThat(first).isEqualTo(UploadResult.UPLOADED);
        assertThat(retried).isEqualTo(UploadResult.ALREADY_EXISTS);
        assertThat(server.storCount()).isEqualTo(1);
    }

    @Test
    void 목록_조회가_거절되면_저장_명령_없이_실패한다() {
        server.reject("NLST");

        assertThatThrownBy(() -> uploader.upload(receipt)).isInstanceOf(ReceiptUploadException.class);
        assertThat(server.storCount()).isZero();
    }

    @Test
    void 저장이_거절되면_성공_없이_실패한다() {
        server.reject("STOR");

        assertThatThrownBy(() -> uploader.upload(receipt)).isInstanceOf(ReceiptUploadException.class);
        assertThat(home.resolve("홍길동_A001.txt")).doesNotExist();
    }

    @Test
    void 서버에_접속할_수_없으면_실패한다() {
        server.stop();

        assertThatThrownBy(() -> uploader.upload(receipt)).isInstanceOf(ReceiptUploadException.class);
    }
}
