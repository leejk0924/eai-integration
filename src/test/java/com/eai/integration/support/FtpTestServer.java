package com.eai.integration.support;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.Authority;
import org.apache.ftpserver.ftplet.DefaultFtpReply;
import org.apache.ftpserver.ftplet.DefaultFtplet;
import org.apache.ftpserver.ftplet.FtpException;
import org.apache.ftpserver.ftplet.FtpRequest;
import org.apache.ftpserver.ftplet.FtpSession;
import org.apache.ftpserver.ftplet.Ftplet;
import org.apache.ftpserver.ftplet.FtpletResult;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.ftpserver.usermanager.impl.WritePermission;

public class FtpTestServer {

    private final FtpServer server;
    private final int port;
    private final AtomicInteger storCount = new AtomicInteger();
    private final Set<String> rejectedCommands = ConcurrentHashMap.newKeySet();

    public FtpTestServer(Path home) throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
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
        Map<String, Ftplet> ftplets = new HashMap<>();
        ftplets.put("test", new Control());
        factory.setFtplets(ftplets);
        server = factory.createServer();
    }

    public void start() throws FtpException {
        server.start();
    }

    public void stop() {
        server.stop();
    }

    public int port() {
        return port;
    }

    public int storCount() {
        return storCount.get();
    }

    public void reject(String command) {
        rejectedCommands.add(command.toUpperCase(Locale.ROOT));
    }

    private class Control extends DefaultFtplet {

        @Override
        public FtpletResult beforeCommand(FtpSession session, FtpRequest request) throws FtpException, IOException {
            String command = request.getCommand().toUpperCase(Locale.ROOT);
            if ("STOR".equals(command)) {
                storCount.incrementAndGet();
            }
            if (rejectedCommands.contains(command)) {
                session.write(new DefaultFtpReply(550, "거절"));
                return FtpletResult.SKIP;
            }
            return FtpletResult.DEFAULT;
        }
    }
}
