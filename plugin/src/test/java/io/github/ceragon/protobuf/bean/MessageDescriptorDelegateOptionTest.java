package io.github.ceragon.protobuf.bean;

import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.EnumDescriptorProto;
import com.google.protobuf.DescriptorProtos.EnumOptions;
import com.google.protobuf.DescriptorProtos.EnumValueDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.DescriptorProtos.MessageOptions;
import com.google.protobuf.Descriptors.FileDescriptor;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 自定义 option 读取的单元测试。
 *
 * <p>插件解析 descriptor 时没有注册 ExtensionRegistry，自定义 option 只会落在
 * UnknownFieldSet 里，所以这里直接按 wire format 造一份 options，不依赖 protoc。
 */
class MessageDescriptorDelegateOptionTest {

    private static MessageOptions messageOptions() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(bos);
        cos.writeInt32(50001, 23003);
        cos.writeString(50002, "LCHeroUpgradeResp");
        cos.writeBool(50003, true);
        cos.writeSInt64(50004, -9);
        cos.writeString(50005, "");
        // repeated option：同一个字段号写两次，考的是「能不能拿到全部值」，不是「取第 0 个」
        cos.writeInt32(50007, 11);
        cos.writeInt32(50007, 22);
        cos.writeString(50008, "first");
        cos.writeString(50008, "second");
        cos.flush();
        return MessageOptions.parseFrom(bos.toByteArray());
    }

    private static MessageDescriptorDelegate message(MessageOptions options) throws Exception {
        DescriptorProto message = DescriptorProto.newBuilder().setName("M").setOptions(options).build();
        FileDescriptorProto file = FileDescriptorProto.newBuilder()
                .setName("probe.proto")
                .setSyntax("proto3")
                .addMessageType(message)
                .build();
        FileDescriptor fd = FileDescriptor.buildFrom(file, new FileDescriptor[0], true);
        return MessageDescriptorDelegate.builder().orig(fd.findMessageTypeByName("M")).build();
    }

    private static EnumDescriptorDelegate enumDesc(EnumOptions options) throws Exception {
        EnumDescriptorProto enumProto = EnumDescriptorProto.newBuilder()
                .setName("E")
                .addValue(EnumValueDescriptorProto.newBuilder().setName("A").setNumber(0))
                .setOptions(options)
                .build();
        FileDescriptorProto file = FileDescriptorProto.newBuilder()
                .setName("probe_enum.proto")
                .setSyntax("proto3")
                .addEnumType(enumProto)
                .build();
        FileDescriptor fd = FileDescriptor.buildFrom(file, new FileDescriptor[0], true);
        return EnumDescriptorDelegate.builder().orig(fd.findEnumTypeByName("E")).build();
    }

    private static MessageDescriptorDelegate delegate() throws Exception {
        return message(messageOptions());
    }

    @Test
    void hasOptionTrueWhenWritten() throws Exception {
        assertTrue(delegate().hasOption(50001));
    }

    @Test
    void hasOptionFalseWhenAbsent() throws Exception {
        assertFalse(delegate().hasOption(50009));
    }

    @Test
    void getOptionIntReadsVarint() throws Exception {
        assertEquals(23003L, delegate().getOptionInt(50001));
    }

    @Test
    void getOptionIntReturnsZeroWhenAbsent() throws Exception {
        assertEquals(0L, delegate().getOptionInt(50009));
    }

    @Test
    void getOptionStringReadsLengthDelimited() throws Exception {
        assertEquals("LCHeroUpgradeResp", delegate().getOptionString(50002));
    }

    @Test
    void getOptionStringReturnsEmptyStringWhenAbsent() throws Exception {
        assertEquals("", delegate().getOptionString(50009));
    }

    @Test
    void hasOptionDistinguishesExplicitEmptyStringFromAbsent() throws Exception {
        MessageDescriptorDelegate delegate = delegate();
        assertEquals("", delegate.getOptionString(50005));
        assertTrue(delegate.hasOption(50005));
        assertFalse(delegate.hasOption(50006));
    }

    @Test
    void getOptionBoolReadsBoolean() throws Exception {
        assertTrue(delegate().getOptionBool(50003));
    }

    @Test
    void getOptionBoolReturnsFalseWhenAbsent() throws Exception {
        assertFalse(delegate().getOptionBool(50009));
    }

    @Test
    void getOptionFieldIsNeverNull() throws Exception {
        MessageDescriptorDelegate delegate = delegate();
        assertNotNull(delegate.getOptionField(50009));
        assertTrue(delegate.getOptionField(50009).getVarintList().isEmpty());
    }

    @Test
    void getOptionFieldExposesRawValue() throws Exception {
        assertEquals(23003L, delegate().getOptionField(50001).getVarintList().get(0));
    }

    @Test
    void getOptionIntListReturnsEveryValue() throws Exception {
        assertEquals(Arrays.asList(11L, 22L), delegate().getOptionIntList(50007));
    }

    @Test
    void getOptionStringListReturnsEveryValue() throws Exception {
        assertEquals(Arrays.asList("first", "second"), delegate().getOptionStringList(50008));
    }

    @Test
    void getOptionListIsEmptyWhenAbsent() throws Exception {
        MessageDescriptorDelegate delegate = delegate();
        assertTrue(delegate.getOptionIntList(50009).isEmpty());
        assertTrue(delegate.getOptionStringList(50009).isEmpty());
    }

    /**
     * 已知限制：sint64 -9 的原始 varint 是 zigzag 编码后的 17，getOptionInt 返回的是原始值。
     * 这条用例锁住 javadoc 里写明的「不支持范围」，将来补上 zigzag 解码时这里要一起改。
     */
    @Test
    void getOptionIntReturnsRawVarintForSInt() throws Exception {
        assertEquals(17L, delegate().getOptionInt(50004));
    }

    @Test
    void enumDescriptorExposesSameOptionApi() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(bos);
        cos.writeInt32(50101, 7);
        cos.writeString(50102, "EnumInfo");
        cos.flush();

        EnumDescriptorDelegate enumDesc = enumDesc(EnumOptions.parseFrom(bos.toByteArray()));
        assertTrue(enumDesc.hasOption(50101));
        assertEquals(7L, enumDesc.getOptionInt(50101));
        assertEquals("EnumInfo", enumDesc.getOptionString(50102));
        assertFalse(enumDesc.hasOption(50109));
        assertEquals("", enumDesc.getOptionString(50109));
    }
}
