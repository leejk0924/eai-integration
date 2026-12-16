package com.eai.integration.adapter.out.ftp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.out.ReceiptUploadException;
import com.eai.integration.application.port.out.ReceiptUploader.UploadResult;
import com.eai.integration.config.FtpProperties;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.Receipt;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.Authority;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.ftpserver.usermanager.impl.WritePermission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FtpReceiptUploaderTest {

    @TempDir
    Path home;

    FtpServer server;
    FtpReceiptUploader uploader;

    final Receipt receipt = Receipt.of("홍길동",
            new Order("A001", "USER01", "ITEM45", "김철수", "서울특별시 강남구", "선글라스", "95000", OrderStatus.RECEIVED));

    @BeforeEach
    void startServer() throws Exception {
        int port = freePort();
        BaseUser user = new BaseUser();
        user.setName("accounting");
        user.setPassword("accounting");
        user.setHomeDirectory(home.toString());
        user.setAuthorities(List.<Authority>of(new WritePermission()));
        FtpServerFactory factory = new FtpServerFactory();
        factory.getUserManager().save(user);
        ListenerFactory listener = new ListenerFactory();
        listener.setPort(port);
        factory.addListener("default", listener.createListener());
        server = factory.createServer();
        server.start();
        uploader = new FtpReceiptUploader(new FtpProperties("localhost", port, "accounting", "accounting", "/"));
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
    void 같은_파일이_있으면_업로드하지_않고_이미_있음으로_돌려준다() throws Exception {
        Files.writeString(home.resolve("홍길동_A001.txt"), receipt.content(), StandardCharsets.UTF_8);
        long modified = Files.getLastModifiedTime(home.resolve("홍길동_A001.txt")).toMillis();

        UploadResult result = uploader.upload(receipt);

        assertThat(result).isEqualTo(UploadResult.ALREADY_EXISTS);
        assertThat(Files.getLastModifiedTime(home.resolve("홍길동_A001.txt")).toMillis()).isEqualTo(modified);
    }

    @Test
    void 같은_이름이지만_크기가_다른_파일이_있으면_실패한다() throws Exception {
        Files.writeString(home.resolve("홍길동_A001.txt"), "일부만", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> uploader.upload(receipt)).isInstanceOf(ReceiptUploadException.class);
        assertThat(Files.readString(home.resolve("홍길동_A001.txt"), StandardCharsets.UTF_8)).isEqualTo("일부만");
    }

    @Test
    void 서버에_접속할_수_없으면_실패한다() {
        server.stop();

        assertThatThrownBy(() -> uploader.upload(receipt)).isInstanceOf(ReceiptUploadException.class);
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
