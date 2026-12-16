package com.eai.integration.application.service;

public final class StageLog {

    private StageLog() {
    }

    public static String success(String traceId, String step, String from, String to) {
        return json(traceId, step, from, to, "success", null);
    }

    public static String failure(String traceId, String step, String from, String to, Throwable error) {
        return json(traceId, step, from, to, "failed", String.valueOf(error));
    }

    public static String success(String traceId, String orderId, String step, String from, String to) {
        return json(traceId, orderId, step, from, to, "success", null);
    }

    public static String failure(String traceId, String orderId, String step, String from, String to, Throwable error) {
        return json(traceId, orderId, step, from, to, "failed", String.valueOf(error));
    }

    private static String json(String traceId, String step, String from, String to, String result, String error) {
        return json(traceId, null, step, from, to, result, error);
    }

    private static String json(String traceId, String orderId, String step, String from, String to, String result, String error) {
        StringBuilder line = new StringBuilder("{");
        field(line, "traceId", traceId).append(',');
        if (orderId != null) {
            field(line, "orderId", orderId).append(',');
        }
        field(line, "step", step).append(',');
        field(line, "from", from).append(',');
        field(line, "to", to).append(',');
        field(line, "result", result);
        if (error != null) {
            line.append(',');
            field(line, "error", error);
        }
        return line.append('}').toString();
    }

    private static StringBuilder field(StringBuilder line, String name, String value) {
        line.append('"').append(name).append("\":\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> line.append("\\\"");
                case '\\' -> line.append("\\\\");
                case '\n' -> line.append("\\n");
                case '\r' -> line.append("\\r");
                case '\t' -> line.append("\\t");
                default -> {
                    if (c < 0x20) {
                        line.append(String.format("\\u%04x", (int) c));
                    } else {
                        line.append(c);
                    }
                }
            }
        }
        return line.append('"');
    }
}
