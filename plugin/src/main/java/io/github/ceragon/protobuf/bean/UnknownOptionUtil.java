package io.github.ceragon.protobuf.bean;

import com.google.protobuf.ByteString;
import com.google.protobuf.UnknownFieldSet;
import com.google.protobuf.UnknownFieldSet.Field;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 按字段号读取自定义 option 的公共实现。
 *
 * <p>插件解析 descriptor 时没有注册 ExtensionRegistry（见 DescriptorLoader），自定义 option
 * 不会被反序列化成已知字段，只能以 UnknownFieldSet 的形式存在，并按 wire type 分散在
 * varint / fixed32 / fixed64 / lengthDelimited / group 五个列表里。所以这里一律按
 * 「字段号 + 列表」读取，不涉及扩展的声明类型。
 */
final class UnknownOptionUtil {

    private UnknownOptionUtil() {
    }

    /**
     * 取原始字段
     *
     * @return 字段不存在时返回 null
     */
    static Field rawField(UnknownFieldSet fieldSet, int number) {
        if (fieldSet == null || !fieldSet.hasField(number)) {
            return null;
        }
        return fieldSet.getField(number);
    }

    static long intValue(Field field) {
        if (field == null || field.getVarintList().isEmpty()) {
            return 0L;
        }
        return field.getVarintList().get(0);
    }

    static boolean boolValue(Field field) {
        return intValue(field) != 0L;
    }

    static String stringValue(Field field) {
        if (field == null || field.getLengthDelimitedList().isEmpty()) {
            return "";
        }
        return field.getLengthDelimitedList().get(0).toStringUtf8();
    }

    static List<Long> intValues(Field field) {
        if (field == null) {
            return Collections.emptyList();
        }
        return field.getVarintList();
    }

    static List<String> stringValues(Field field) {
        if (field == null) {
            return Collections.emptyList();
        }
        return field.getLengthDelimitedList().stream()
                .map(ByteString::toStringUtf8)
                .collect(Collectors.toList());
    }
}
