package com.eai.integration.adapter.out.ftp;

import com.eai.integration.application.port.out.ReceiptUploader;
import com.eai.integration.application.port.out.ReceiptUploadException;
import com.eai.integration.config.FtpProperties;
import com.eai.integration.domain.Receipt;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPReply;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FtpReceiptUploader implements ReceiptUploader {

    private static final int TIMEOUT_MILLIS = 10_000;

    private final FtpProperties properties;

    @Override
    public UploadResult upload(Receipt receipt) {
        FTPClient client = new FTPClient();
        client.setControlEncoding(StandardCharsets.UTF_8.name());
        client.setConnectTimeout(TIMEOUT_MILLIS);
        client.setDefaultTimeout(TIMEOUT_MILLIS);
        client.setDataTimeout(Duration.ofMillis(TIMEOUT_MILLIS));
        try {
            connect(client);
            return uploadIfAbsent(client, receipt);
        } catch (IOException e) {
            throw new ReceiptUploadException("FTP 업로드 실패: " + receipt.fileName(), e);
        } finally {
            disconnect(client);
        }
    }

    private void connect(FTPClient client) throws IOException {
        client.connect(properties.host(), properties.port());
        require(client, FTPReply.isPositiveCompletion(client.getReplyCode()), "FTP 접속 거절");
        require(client, client.login(properties.username(), properties.password()), "FTP 로그인 실패");
        client.enterLocalPassiveMode();
        require(client, client.setFileType(FTP.BINARY_FILE_TYPE), "바이너리 모드 설정 실패");
        require(client, client.changeWorkingDirectory(properties.remoteDir()), "원격 디렉터리 이동 실패: " + properties.remoteDir());
    }

    private UploadResult uploadIfAbsent(FTPClient client, Receipt receipt) throws IOException {
        byte[] content = receipt.bytes();
        FTPFile existing = find(client, receipt.fileName());
        if (existing != null) {
            if (existing.getSize() != content.length) {
                throw new ReceiptUploadException("같은 이름의 파일이 있으나 크기가 다르다: " + receipt.fileName());
            }
            return UploadResult.ALREADY_EXISTS;
        }
        require(client, client.storeFile(receipt.fileName(), new ByteArrayInputStream(content)), "파일 저장 실패");
        return UploadResult.UPLOADED;
    }

    private FTPFile find(FTPClient client, String fileName) throws IOException {
        FTPFile[] files = client.listFiles();
        require(client, FTPReply.isPositiveCompletion(client.getReplyCode()), "목록 조회 실패");
        return Arrays.stream(files)
                .filter(file -> file.isFile() && fileName.equals(file.getName()))
                .findFirst()
                .orElse(null);
    }

    private static void require(FTPClient client, boolean condition, String message) {
        if (!condition) {
            throw new ReceiptUploadException(message + ": " + client.getReplyString());
        }
    }

    private static void disconnect(FTPClient client) {
        if (!client.isConnected()) {
            return;
        }
        try {
            client.logout();
        } catch (IOException ignored) {
        } finally {
            try {
                client.disconnect();
            } catch (IOException ignored) {
            }
        }
    }
}
