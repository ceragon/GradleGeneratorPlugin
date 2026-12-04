package io.github.ceragon;

import com.google.protobuf.DescriptorProtos;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 新增能力的功能测试：
 * 1）把扫描根写进 includeDirectories 后，子目录文件 + 跨目录带前缀 import 能编译通过；
 * 2）includeDirectoriesFirst=false 时规范名保持裸文件名，true（默认）时与旧版本一致（带目录前缀）；
 * 3）protoPathMatch 按「相对输入根的路径」分派生成目标，并与 protoNameMatch 叠加生效。
 */
class ProtoPathMatchFunctionalTest {

    @Test
    void subDirFileWithPrefixedImportCompiles() throws IOException {
        File projectDir = prepareSubDirProject("prefixedImport");
        writeString(new File(projectDir, "build.gradle"), ""
                + "plugins { id('io.github.ceragon.proto') }\n"
                + "\n"
                + "proto {\n"
                + "    // 让 import \"cs/X.proto\" 能解析：扫描根也要当成 protoc 的 -I\n"
                + "    includeDirectories = [baseDir('protofiles')]\n"
                + "    outputTargets {\n"
                + "        javaAll { type = 'java' }\n"
                + "    }\n"
                + "}\n");

        runProto(projectDir);

        File genDir = new File(projectDir, "build/generated-sources/javaAll/demo");
        assertTrue(new File(genDir, "X.java").exists(),
                "cs/X.proto 应生成 X.java，输出目录内容：" + listNames(genDir));
        assertTrue(new File(genDir, "Y.java").exists(),
                "db/Y.proto 里的 import \"cs/X.proto\" 能解析，Y.java 应生成，输出目录内容：" + listNames(genDir));
    }

    @Test
    void canonicalNameStaysBareWhenIncludesComeAfterParent() throws IOException {
        File projectDir = prepareNestedProject("bareName");
        writeString(new File(projectDir, "build.gradle"), ""
                + "plugins { id('io.github.ceragon.proto') }\n"
                + "\n"
                + "proto {\n"
                + "    includeDirectories = [baseDir('protofiles')]\n"
                + "    includeDirectoriesFirst = false\n"
                + "    outputTargets {\n"
                + "        descOnly { type = 'descriptor' }\n"
                + "    }\n"
                + "}\n");

        runProto(projectDir);

        File descDir = new File(projectDir, "build/generated-sources/descOnly");
        assertEquals("Z.proto", descriptorName(new File(descDir, "Z.desc")),
                "includeDirectoriesFirst=false 时父目录先命中，规范名必须是裸文件名，目录内容：" + listNames(descDir));
        // 整树一次编译（内部 temp-descriptor）也要保持同一个裸规范名
        assertEquals("Z.proto", descriptorName(new File(projectDir, "build/temp-descriptor/temp.desc")),
                "整树编译的规范名同样应是裸文件名");
    }

    @Test
    void includeDirectoriesFirstKeepsDirectoryPrefixedCanonicalName() throws IOException {
        File projectDir = prepareNestedProject("prefixedName");
        writeString(new File(projectDir, "build.gradle"), ""
                + "plugins { id('io.github.ceragon.proto') }\n"
                + "\n"
                + "proto {\n"
                + "    includeDirectories = [baseDir('protofiles')]\n"
                + "    outputTargets {\n"
                + "        descOnly { type = 'descriptor' }\n"
                + "    }\n"
                + "}\n");

        runProto(projectDir);

        File descDir = new File(projectDir, "build/generated-sources/descOnly");
        assertEquals("nested/Z.proto", descriptorName(new File(descDir, "Z.desc")),
                "默认 includeDirectoriesFirst=true 时 includeDirectories 先命中，规范名带目录前缀，与旧版本一致");
    }

    @Test
    void includesAfterParentFailWithHintWhenPrefixedImportTargetsAnotherInput() throws IOException {
        File projectDir = prepareSubDirProject("orderHint");
        writeString(new File(projectDir, "build.gradle"), ""
                + "plugins { id('io.github.ceragon.proto') }\n"
                + "\n"
                + "proto {\n"
                + "    includeDirectories = [baseDir('protofiles')]\n"
                + "    includeDirectoriesFirst = false\n"
                + "    outputTargets {\n"
                + "        javaAll { type = 'java' }\n"
                + "    }\n"
                + "}\n");

        BuildResult result = runProtoExpectFailure(projectDir);

        String output = result.getOutput();
        assertTrue(output.contains("includeDirectoriesFirst = true"),
                "失败提示应引导打开 includeDirectoriesFirst，实际输出：\n" + output);
    }

    @Test
    void protoPathMatchDispatchesByDirectory() throws IOException {
        File projectDir = prepareProject("pathDispatch");
        writeString(new File(projectDir, "build.gradle"), ""
                + "plugins { id('io.github.ceragon.proto') }\n"
                + "\n"
                + "proto {\n"
                + "    outputTargets {\n"
                + "        csOnly {\n"
                + "            type = 'java'\n"
                + "            protoPathMatch = ['cs/.*']\n"
                + "        }\n"
                + "        dbOnly {\n"
                + "            type = 'java'\n"
                + "            protoPathMatch = ['db/.*']\n"
                + "        }\n"
                + "    }\n"
                + "}\n");

        runProto(projectDir);

        File csDir = new File(projectDir, "build/generated-sources/csOnly/demo");
        File dbDir = new File(projectDir, "build/generated-sources/dbOnly/demo");
        assertTrue(new File(csDir, "X.java").exists(), "cs/.* 应命中 X.proto，目录内容：" + listNames(csDir));
        assertFalse(new File(csDir, "Y.java").exists(), "cs/.* 不应命中 db/Y.proto，目录内容：" + listNames(csDir));
        assertTrue(new File(dbDir, "Y.java").exists(), "db/.* 应命中 Y.proto，目录内容：" + listNames(dbDir));
        assertFalse(new File(dbDir, "X.java").exists(), "db/.* 不应命中 cs/X.proto，目录内容：" + listNames(dbDir));
    }

    @Test
    void protoNameMatchAndProtoPathMatchMustBothMatch() throws IOException {
        File projectDir = prepareProject("pathAndName");
        writeString(new File(projectDir, "build.gradle"), ""
                + "plugins { id('io.github.ceragon.proto') }\n"
                + "\n"
                + "proto {\n"
                + "    outputTargets {\n"
                + "        mismatch {\n"
                + "            type = 'java'\n"
                + "            protoNameMatch = [java.util.regex.Pattern.quote('Y.proto')]\n"
                + "            protoPathMatch = ['cs/.*']\n"
                + "        }\n"
                + "        match {\n"
                + "            type = 'java'\n"
                + "            protoNameMatch = [java.util.regex.Pattern.quote('X.proto')]\n"
                + "            protoPathMatch = ['cs/.*']\n"
                + "        }\n"
                + "    }\n"
                + "}\n");

        runProto(projectDir);

        File mismatchDir = new File(projectDir, "build/generated-sources/mismatch/demo");
        File matchDir = new File(projectDir, "build/generated-sources/match/demo");
        assertEquals(0, listFiles(mismatchDir).length,
                "文件名命中但路径不命中，两个条件都要满足，目录内容：" + listNames(mismatchDir));
        assertTrue(new File(matchDir, "X.java").exists(),
                "文件名与路径都命中才生成，目录内容：" + listNames(matchDir));
        assertEquals(1, listFiles(matchDir).length, "只应生成 X.java，目录内容：" + listNames(matchDir));
    }

    private File prepareProject(String name) throws IOException {
        File projectDir = new File("build/functionalTestProtoPathMatch/" + name);
        deleteRecursively(projectDir);
        File protoRoot = new File(projectDir, "protofiles");
        assertTrue(new File(protoRoot, "cs").mkdirs(), "failed to create cs dir");
        assertTrue(new File(protoRoot, "db").mkdirs(), "failed to create db dir");
        writeString(new File(projectDir, "settings.gradle"), "");
        writeString(new File(protoRoot, "cs/X.proto"), proto("XMsg", null));
        writeString(new File(protoRoot, "db/Y.proto"), proto("YMsg", null));
        return projectDir;
    }

    private File prepareSubDirProject(String name) throws IOException {
        File projectDir = new File("build/functionalTestProtoPathMatch/" + name);
        deleteRecursively(projectDir);
        File protoRoot = new File(projectDir, "protofiles");
        assertTrue(new File(protoRoot, "cs").mkdirs(), "failed to create cs dir");
        assertTrue(new File(protoRoot, "db").mkdirs(), "failed to create db dir");
        writeString(new File(projectDir, "settings.gradle"), "");
        writeString(new File(protoRoot, "cs/X.proto"), proto("XMsg", null));
        writeString(new File(protoRoot, "db/Y.proto"), proto("YMsg", "cs/X.proto"));
        return projectDir;
    }

    private File prepareNestedProject(String name) throws IOException {
        File projectDir = new File("build/functionalTestProtoPathMatch/" + name);
        deleteRecursively(projectDir);
        File nestedDir = new File(projectDir, "protofiles/nested");
        assertTrue(nestedDir.mkdirs(), "failed to create nested dir");
        writeString(new File(projectDir, "settings.gradle"), "");
        writeString(new File(nestedDir, "Z.proto"), proto("ZMsg", null));
        return projectDir;
    }

    private String proto(String messageName, String importPath) {
        StringBuilder builder = new StringBuilder();
        builder.append("syntax = \"proto3\";\n");
        builder.append("package demo;\n");
        if (importPath != null) {
            builder.append("import \"").append(importPath).append("\";\n");
        }
        builder.append("message ").append(messageName).append(" {\n");
        builder.append("  string name = 1;\n");
        builder.append("}\n");
        return builder.toString();
    }

    private String descriptorName(File descriptorFile) throws IOException {
        assertTrue(descriptorFile.exists(), "descriptor 没生成：" + descriptorFile);
        DescriptorProtos.FileDescriptorSet set = DescriptorProtos.FileDescriptorSet.parseFrom(
                Files.readAllBytes(descriptorFile.toPath()));
        assertEquals(1, set.getFileCount(), "只应有一个 proto 文件，实际=" + set);
        return set.getFile(0).getName();
    }

    private BuildResult runProto(File projectDir) {
        GradleRunner runner = GradleRunner.create();
        runner.forwardOutput();
        runner.withPluginClasspath();
        runner.withArguments("proto");
        runner.withProjectDir(projectDir);
        return runner.build();
    }

    private BuildResult runProtoExpectFailure(File projectDir) {
        GradleRunner runner = GradleRunner.create();
        runner.forwardOutput();
        runner.withPluginClasspath();
        runner.withArguments("proto");
        runner.withProjectDir(projectDir);
        return runner.buildAndFail();
    }

    private File[] listFiles(File dir) {
        File[] files = dir.listFiles();
        return files == null ? new File[0] : files;
    }

    private String listNames(File dir) {
        File[] files = listFiles(dir);
        StringBuilder builder = new StringBuilder();
        for (File file : files) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(file.getName());
        }
        return builder.length() == 0 ? "<empty>" : builder.toString();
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

    private void writeString(File file, String string) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            assertTrue(parent.mkdirs(), "failed to create " + parent);
        }
        try (Writer writer = new FileWriter(file)) {
            writer.write(string);
        }
    }
}