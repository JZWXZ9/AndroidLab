package server.protocol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 处理字段值为字符串或整数的扁平 JSON 对象。 */
public final class JsonUtil {
    // 预编译正则，识别字符串、整数和分隔符
    private static final Pattern TOKEN = Pattern.compile(
            "\\s*(?:\"((?:[^\"\\\\\\x00-\\x1f]|\\\\(?:[\"\\\\/bfnrt]|u[0-9a-fA-F]{4}))*+)\""
                    + "|(-?(?:0|[1-9][0-9]*))|([{}:,]))");

    /** 构造方法设为私有，防止外部创建实例。 */
    private JsonUtil() {}

    /** 把一条 JSON 消息解析成字段表。 */
    public static Map<String, Object> parse(String json) {
        // 准备匹配器和字段表，检查开头的左花括号
        Matcher tokens = TOKEN.matcher(json);
        Map<String, Object> fields = new LinkedHashMap<>();
        if (!Character.valueOf('{').equals(next(tokens))) {
            throw invalidJson();
        }
        // 对象非空时，逐对读取字段名和字段值
        Object key = next(tokens);
        if (!Character.valueOf('}').equals(key)) {
            while (true) {
                if (!(key instanceof String name) || !Character.valueOf(':').equals(next(tokens))) {
                    throw invalidJson();
                }
                Object value = next(tokens);
                if (!(value instanceof String) && !(value instanceof Long)) {
                    throw invalidJson();
                }
                fields.put(name, value);
                // 逗号后继续读取，遇到右花括号就结束
                Object separator = next(tokens);
                if (Character.valueOf('}').equals(separator)) {
                    break;
                }
                if (!Character.valueOf(',').equals(separator)) {
                    throw invalidJson();
                }
                key = next(tokens);
            }
        }
        // 对象结束后只允许出现空白字符
        if (!json.substring(tokens.regionStart()).isBlank()) {
            throw invalidJson();
        }
        return fields;
    }

    /** 读取字符串字段，缺失或类型不符返回 null。 */
    public static String string(Map<String, Object> fields, String key) {
        return fields.get(key) instanceof String value ? value : null;
    }

    /** 整数缺失、类型不符或越界时返回 null。 */
    public static Integer integer(Map<String, Object> fields, String key) {
        if (fields.get(key) instanceof Long value && value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
            return value.intValue();
        }
        return null;
    }

    /** 将成对传入的字段名和值拼成 JSON 对象。 */
    public static String object(Object... fields) {
        StringBuilder json = new StringBuilder("{");
        for (int i = 0; i < fields.length; i += 2) {
            if (i > 0) {
                json.append(',');
            }
            // 给字段名和字符串值加引号，数字直接写入
            quote(json, (String) fields[i]);
            json.append(':');
            if (fields[i + 1] instanceof String value) {
                quote(json, value);
            } else {
                json.append(fields[i + 1]);
            }
        }
        return json.append('}').toString();
    }

    /** 读取下一个字符串、整数或分隔符。 */
    private static Object next(Matcher tokens) {
        if (!tokens.lookingAt()) {
            throw invalidJson();
        }
        Object value;
        if (tokens.group(1) != null) {
            value = unescape(tokens.group(1));
        } else if (tokens.group(2) != null) {
            value = Long.valueOf(tokens.group(2));
        } else {
            value = tokens.group(3).charAt(0);
        }
        // 把匹配起点移到刚读完的内容之后
        tokens.region(tokens.end(), tokens.regionEnd());
        return value;
    }

    /** 把 JSON 转义序列还原成原始字符。 */
    private static String unescape(String value) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current != '\\') {
                result.append(current);
                continue;
            }
            // 识别反斜杠后的转义符和 Unicode 编码
            char escaped = value.charAt(++i);
            switch (escaped) {
                case 'b' -> result.append('\b');
                case 'f' -> result.append('\f');
                case 'n' -> result.append('\n');
                case 'r' -> result.append('\r');
                case 't' -> result.append('\t');
                case 'u' -> {
                    result.append((char) Integer.parseInt(value.substring(i + 1, i + 5), 16));
                    i += 4;
                }
                default -> result.append(escaped);
            }
        }
        return result.toString();
    }

    /** 给字符串加双引号，并转义特殊字符。 */
    private static void quote(StringBuilder json, String value) {
        json.append('"');
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            switch (current) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                case '\n' -> json.append("\\n");
                case '\r' -> json.append("\\r");
                case '\t' -> json.append("\\t");
                default -> {
                    if (current < ' ') {
                        json.append(String.format("\\u%04x", (int) current));
                    } else {
                        json.append(current);
                    }
                }
            }
        }
        json.append('"');
    }

    /** 统一创建 JSON 格式错误异常。 */
    private static IllegalArgumentException invalidJson() {
        return new IllegalArgumentException("JSON 格式错误");
    }
}
