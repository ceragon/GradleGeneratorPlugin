package io.github.ceragon.protobuf.bean;

import com.google.protobuf.DescriptorProtos.SourceCodeInfo;
import com.google.protobuf.DescriptorProtos.SourceCodeInfo.Location;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.UnknownFieldSet.Field;
import lombok.Builder;

import java.util.List;
import java.util.stream.Collectors;

/**
 * proto的单个消息的描述信息代理类
 */
@Builder
public class MessageDescriptorDelegate implements IProtoDesc {
    private Descriptor orig;
    private SourceCodeInfo sourceCodeInfo;
    private Location location;

    private List<FieldDescriptorDelegate> fieldList;
    private List<MessageDescriptorDelegate> messageList;
    private List<EnumDescriptorDelegate> enumList;

    /**
     * 消息的原始描述信息, 全部接口详见 https://developers.google.com/protocol-buffers/docs/reference/java/com/google/protobuf/Descriptors.Descriptor.html
     *
     * @return 原始描述信息
     */
    public Descriptor getOrig() {
        return orig;
    }

    /**
     * 消息的原始注释信息，详见：https://developers.google.com/protocol-buffers/docs/reference/java/com/google/protobuf/DescriptorProtos.SourceCodeInfo.Location.html
     *
     * @return 注释原始信息
     */
    public Location getLocation() {
        return location;
    }

    /**
     * 获取消息的全部字段描述信息
     *
     * @return 全部的字段描述信息
     */
    public List<FieldDescriptorDelegate> getFieldList() {
        if (fieldList == null) {
            fieldList = orig.getFields().stream().map(descriptor -> {
                Location location = DescriptorUtils.getLocationOfField(sourceCodeInfo, this.location.getPathList(), descriptor.getIndex());
                return FieldDescriptorDelegate.builder().orig(descriptor).sourceCodeInfo(sourceCodeInfo).location(location).build();

            }).collect(Collectors.toList());
        }
        return fieldList;
    }

    /**
     * 获取消息定义的内部消息列表，例如：
     * message Foo {
     *     message Inner {
     *         int32 bar = 1;
     *     }
     *     Inner inner = 1;
     * }
     * 这里获取的就是所有的Inner
     * @return 内部消息列表
     */
    public List<MessageDescriptorDelegate> getMessageList() {
        if (messageList == null) {
            messageList = orig.getNestedTypes().stream().map(descriptor -> {
                Location location = DescriptorUtils.getLocationOfMessage(sourceCodeInfo, this.location.getPathList(), descriptor.getIndex());
                return MessageDescriptorDelegate.builder().orig(descriptor).sourceCodeInfo(sourceCodeInfo).location(location).build();
            }).collect(Collectors.toList());
        }
        return messageList;
    }
    /**
     * 获取消息定义的内部枚举列表，例如：
     * message Foo {
     *     enum Inner {
     *         BAR = 0;
     *     }
     *     Inner inner = 1;
     * }
     * 这里获取的就是所有的Inner
     * @return 内部枚举列表
     */
    public List<EnumDescriptorDelegate> getEnumList() {
        if (enumList == null) {
            enumList = orig.getEnumTypes().stream().map(descriptor -> {
                Location location = DescriptorUtils.getLocationOfEnum(sourceCodeInfo, this.location.getPathList(), descriptor.getIndex());
                return EnumDescriptorDelegate.builder().orig(descriptor).sourceCodeInfo(sourceCodeInfo).location(location).build();
            }).collect(Collectors.toList());
        }
        return enumList;
    }

    /**
     * 字段不存在时返回 null，仅供内部判断存在性用
     */
    private Field rawOptionField(int number) {
        return UnknownOptionUtil.rawField(orig.getOptions().getUnknownFields(), number);
    }

    /**
     * 判断消息上是否写了指定的自定义 option。
     * <p>用于区分「没写」和「写了 0 / 空串」——{@link #getOptionInt(int)} 在这两种情况下的返回值都是 0。
     *
     * @param number option 字段的唯一Id，详见 https://developers.google.com/protocol-buffers/docs/overview?hl=en#options
     * @return true 表示写了
     */
    public boolean hasOption(int number) {
        return rawOptionField(number) != null;
    }

    /**
     * 获取消息上指定的 option 的原始值，不关心它是什么类型。
     * <p>字段不存在时返回空对象而不是 null：Velocity 对 null 调用方法时不会报错，而是把引用
     * 原样输出到产物里，这种静默失败很难排查。
     * <p>需要自行解码时用它，例如 bytes 型 option：
     * <pre>$msg.getOptionField(50006).getLengthDelimitedList().get(0).toByteArray()</pre>
     *
     * @param number option 字段的唯一Id，详见 https://developers.google.com/protocol-buffers/docs/overview?hl=en#options
     * @return 原始字段，字段不存在时返回空对象
     */
    public Field getOptionField(int number) {
        Field field = rawOptionField(number);
        return field == null ? Field.getDefaultInstance() : field;
    }

    /**
     * 获取消息中定义的 option 字段，返回值为整型
     * <p>只读 varint 列表，因此对 int32 / int64 / uint32 / bool / enum 型 option 是正确的；
     * uint64（值 &gt;= 2^63）、sint32 / sint64（zigzag）、fixed32 / fixed64、float / double、
     * string / bytes 型 option 不要用本方法。
     *
     * @param number option 字段的唯一Id，详见 https://developers.google.com/protocol-buffers/docs/overview?hl=en#options
     * @return 将 option 字段的值以整型返回，默认值为 0
     */
    public long getOptionInt(int number) {
        return UnknownOptionUtil.intValue(rawOptionField(number));
    }

    /**
     * 获取消息中定义的 option 字段，返回值为字符串（string / bytes 型 option）
     * <p>只读 lengthDelimited 列表。消息型 option（例如 google.api.http）在 wire 上同样是
     * length-delimited，用本方法会把序列化后的字节当 UTF-8 硬解出一串乱码、且不会报错；
     * 这类 option 请改用 {@link #getOptionField(int)} 取原始字节自行解析。
     *
     * @param number option 字段的唯一Id，详见 https://developers.google.com/protocol-buffers/docs/overview?hl=en#options
     * @return option 的字符串值，字段不存在时返回空字符串（不是 null）
     */
    public String getOptionString(int number) {
        return UnknownOptionUtil.stringValue(rawOptionField(number));
    }

    /**
     * 获取消息中定义的 option 字段，返回值为布尔
     * <p>无法区分「没写」和「写了 false」，需要区分时用 {@link #hasOption(int)}。
     *
     * @param number option 字段的唯一Id，详见 https://developers.google.com/protocol-buffers/docs/overview?hl=en#options
     * @return option 的布尔值，默认值为 false
     */
    public boolean getOptionBool(int number) {
        return UnknownOptionUtil.boolValue(rawOptionField(number));
    }

    /**
     * 获取消息中定义的 repeated option 的全部整型值
     * <p>与 {@link #getOptionInt(int)} 不同，本方法不会只取第 0 个。
     *
     * @param number option 字段的唯一Id
     * @return 全部整型值，字段不存在时返回空列表
     */
    public List<Long> getOptionIntList(int number) {
        return UnknownOptionUtil.intValues(rawOptionField(number));
    }

    /**
     * 获取消息中定义的 repeated option 的全部字符串值
     *
     * @param number option 字段的唯一Id
     * @return 全部字符串值，字段不存在时返回空列表
     */
    public List<String> getOptionStringList(int number) {
        return UnknownOptionUtil.stringValues(rawOptionField(number));
    }

    /**
     * 获取 message 所在 proto 文件中定义的 java 包名
     *
     * @return java 包名
     */
    public String getJavaPackage() {
        return orig.getFile().getOptions().getJavaPackage();
    }

    /**
     * 获取消息的名称
     *
     * @return 消息名称
     */
    public String getName() {
        return orig.getName();
    }

    /**
     * 获取此 message 中依赖的包名。(该方法目前处于测试状态)
     * 如：字段是枚举类型，字段是另外一个 message 类型, 字段是 proto的 ByteString 类型
     *
     * @return 依赖的所有包名
     */
    public List<String> getDependencyPackage() {
        return fieldList.stream().filter(field -> {
            switch (field.getOrig().getJavaType()) {
                case BYTE_STRING:
                case ENUM:
                case MESSAGE:
                    return true;
                default:
                    return false;
            }
        }).map(field -> {
            switch (field.getOrig().getJavaType()) {
                case ENUM:
                    return field.getOrig().getEnumType().getFullName();
                case MESSAGE:
                    return field.getOrig().getMessageType().getFullName();
                case BYTE_STRING:
                    return "com.google.protobuf.ByteString";
                default:
                    return "";
            }
        }).collect(Collectors.toList());
    }

}
