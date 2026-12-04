package io.github.ceragon.protobuf.protoc.util;

import com.github.os72.protocjar.Protoc;
import com.github.os72.protocjar.ProtocVersion;
import com.google.protobuf.DescriptorProtos;
import io.github.ceragon.PluginContext;
import io.github.ceragon.protobuf.constant.ContextKey;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用真实 protoc 校验 includeDirectories 的位置对 -I 的影响：
 * 把输入根写进 includeDirectories 后，includeDirectoriesFirst=false 能让带前缀 import 解析、
 * 同时保住裸规范名；true（默认）则与旧版本一致，规范名带目录前缀。
 * <p>
 * protoc 由 protoc-jar 从依赖里解出来，不联网；工作目录放在 build/ 下，
 * 避免 %TEMP% 下子进程写文件的权限问题。
 */
class ProtocIncludeOrderTest {
    // 必须是绝对路径：protoc 要求 --proto_path 是输入文件名的精确前缀，相对路径和绝对路径混用会被它拒绝
    private static final File WORK_ROOT = new File("build/testProtocIncludeOrder").getAbsoluteFile();

    private String protocCommand;

    @BeforeEach
    void setUp() throws Exception {
        Project project = ProjectBuilder.builder().build();
        PluginContext.init(project);
        final String version = ProtocVersion.PROTOC_VERSION.mVersion;
        PluginContext.buildContext().setValue(ContextKey.PROTOC_VERSION, version);
        PluginContext.buildContext().setValue(ContextKey.INCLUDE_IMPORTS, false);
        protocCommand = CommandUtil.buildProtocExe(null, version);
        deleteRecursively(WORK_ROOT);
        assertTrue(WORK_ROOT.mkdirs(), "failed to create " + WORK_ROOT);
    }

    /**
     * includeDirectoriesFirst=false（父目录在前）：带前缀 import 由 includeDirectories 兜住，规范名是裸文件名。
     */
    @Test
    void subDirFileWithPrefixedImportCompilesAndKeepsBareCanonicalName() throws Exception {
        File protoRoot = prepareProtoRoot("default");
        File outputDir = newDir("default-out");
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int ret = runDescriptor(protoRoot, protoRoot, false, outputDir, err);

        assertEquals(0, ret, "子目录文件 + 带前缀 import 应当编译通过，protoc stderr=" + err);
        DescriptorProtos.FileDescriptorSet set = readDescriptor(new File(outputDir, "Y.desc"));
        assertEquals(1, set.getFileCount(), "只应生成 Y.proto 一个文件的描述，实际=" + set);
        assertEquals("Y.proto", set.getFile(0).getName(), "规范名必须仍是裸文件名");
        assertTrue(set.getFile(0).getDependencyList().contains("cs/X.proto"),
                "Y.proto 的依赖里应有 cs/X.proto，实际=" + set.getFile(0).getDependencyList());
    }

    /**
     * 默认顺序（includeDirectoriesFirst=true）：includeDirectories 先命中，规范名带目录前缀，与旧版本一致。
     */
    @Test
    void includeDirectoriesFirstMakesCanonicalNameDirectoryPrefixed() throws Exception {
        File protoRoot = prepareProtoRoot("rootFirst");
        File outputDir = newDir("rootFirst-out");
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int ret = runDescriptor(protoRoot, protoRoot, true, outputDir, err);

        assertEquals(0, ret, "输入根在前时也应能编译通过，protoc stderr=" + err);
        DescriptorProtos.FileDescriptorSet set = readDescriptor(new File(outputDir, "Y.desc"));
        assertEquals("db/Y.proto", set.getFile(0).getName(),
                "includeDirectoriesFirst=true 时 includeDirectories 先命中，规范名带目录前缀，与旧版本一致");
    }

    /**
     * 不配 includeDirectories（只给文件自己的父目录 -I）：带前缀 import 一定失败，这是本次改动的动机。
     */
    @Test
    void withoutIncludeDirectoriesPrefixedImportFails() throws Exception {
        File protoRoot = prepareProtoRoot("noRoot");
        File outputDir = newDir("noRoot-out");
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int ret = runDescriptor(protoRoot, null, false, outputDir, err);

        assertNotEquals(0, ret, "旧行为下 import \"cs/X.proto\" 解析不到，protoc 应当失败");
        String message = err.toString();
        assertTrue(message.contains("cs/X.proto"), "报错里应提到 cs/X.proto，protoc stderr=" + message);
    }

    private int runDescriptor(File protoRoot, File includeRoot, boolean includeDirectoriesFirst,
                              File outputDir, ByteArrayOutputStream err) throws Exception {
        List<File> includeDirectories = includeRoot == null
                ? new ArrayList<>()
                : new ArrayList<>(Collections.singletonList(includeRoot));
        File protoFile = new File(protoRoot, "db/Y.proto");
        Collection<String> cmd = OutputTargetUtil.buildCommand(includeDirectories, includeDirectoriesFirst,
                protoFile, "descriptor", null, outputDir.getAbsolutePath(), null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        return Protoc.runProtoc(protocCommand, new ArrayList<>(cmd), out, err);
    }

    private DescriptorProtos.FileDescriptorSet readDescriptor(File descriptorFile) throws IOException {
        assertTrue(descriptorFile.exists(), "descriptor 没生成：" + descriptorFile);
        return DescriptorProtos.FileDescriptorSet.parseFrom(Files.readAllBytes(descriptorFile.toPath()));
    }

    private File prepareProtoRoot(String name) throws IOException {
        File root = new File(new File(WORK_ROOT, name), "protofiles");
        writeString(new File(root, "cs/X.proto"), ""
                + "syntax = \"proto3\";\n"
                + "package demo;\n"
                + "message XMsg {\n"
                + "  string id = 1;\n"
                + "}\n");
        writeString(new File(root, "db/Y.proto"), ""
                + "syntax = \"proto3\";\n"
                + "package demo;\n"
                + "import \"cs/X.proto\";\n"
                + "message YMsg {\n"
                + "  XMsg x = 1;\n"
                + "}\n");
        return root;
    }

    private File newDir(String name) {
        File dir = new File(WORK_ROOT, name);
        assertTrue(dir.mkdirs(), "failed to create " + dir);
        return dir;
    }

    private void writeString(File file, String string) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            assertTrue(parent.mkdirs(), "failed to create " + parent);
        }
        try (Writer writer = new FileWriter(file)) {
            writer.write(string);
        }
    }

    private void deleteRecursively(File file) {
        if (!file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
