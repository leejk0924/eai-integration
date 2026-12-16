package com.eai.integration.application.port.out;

import java.util.List;

public interface AdminNotifier {

    void notify(Notice notice);

    record Notice(String title, List<String> lines) {

        public Notice {
            lines = List.copyOf(lines);
        }
    }
}
