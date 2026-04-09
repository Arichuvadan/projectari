package com.projectari.voting;

public final class JsonUtil {
    private JsonUtil() {
    }

    public static String escape(String value) {
        if (value == null) {
            return "";
        }

        StringBuilder output = new StringBuilder();
        for (char character : value.toCharArray()) {
            switch (character) {
                case '\\' -> output.append("\\\\");
                case '"' -> output.append("\\\"");
                case '\n' -> output.append("\\n");
                case '\r' -> output.append("\\r");
                case '\t' -> output.append("\\t");
                default -> output.append(character);
            }
        }
        return output.toString();
    }

    public static String field(String name, String value) {
        return "\"" + name + "\":\"" + escape(value) + "\"";
    }

    public static String field(String name, boolean value) {
        return "\"" + name + "\":" + value;
    }

    public static String field(String name, int value) {
        return "\"" + name + "\":" + value;
    }
}
