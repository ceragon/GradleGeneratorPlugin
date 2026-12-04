package io.github.ceragon.protobuf.protoc.util;

import io.github.ceragon.PluginContext;
import io.github.ceragon.protobuf.constant.ContextKey;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import io.github.ceragon.util.PluginTaskException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 校验 outputTargets 拼装出的 protoc 命令行：插件路径、通用 --<type>_opt 与 -I 目录。
 */
class OutputTargetUtilTest {

    private static final String PROTOC_VERSION = "3.16.0";

    private final List<File> includeDirectories = new ArrayList<>();
    private boolean includeDirectoriesFirst = true;

    @TempDir
    File tempDir;

    @BeforeEach
    void setUp() {
        Project project = ProjectBuilder.builder().build();
        PluginContext.init(project);
        PluginContext.buildContext().setValue(ContextKey.PROTOC_VERSION, PROTOC_VERSION);
        PluginContext.buildContext().setValue(ContextKey.INCLUDE_IMPORTS, false);
        includeDirectories.clear();
        includeDirectoriesFirst = true;
    }

    private Collection<String> command(File protoFile, String type, String pluginPath, String outputOptions) throws Exception {
        return OutputTargetUtil.buildCommand(includeDirectories, includeDirectoriesFirst, protoFile, type,
                pluginPath, "out", outputOptions);
    }

    private Collection<String> command(String type, String pluginPath, String outputOptions) throws Exception {
        return command(new File("demo/Demo.proto"), type, pluginPath, outputOptions);
    }

    private int indexOfInclude(Collection<String> cmd, String path) {
        return new ArrayList<>(cmd).indexOf("-I" + path);
    }

    private int countInclude(Collection<String> cmd, String path) {
        int count = 0;
        for (String arg : cmd) {
            if (("-I" + path).equals(arg)) {
                count++;
            }
        }
        return count;
    }

    @Test
    void builtinTypeGetsOutputOptions() throws Exception {
        Collection<String> cmd = command("java", null, "annotate_code=true");
        assertTrue(cmd.contains("--java_out=out"), "cmd=" + cmd);
        assertTrue(cmd.contains("--java_opt=annotate_code=true"), "非 js 类型统一走 --<type>_opt，cmd=" + cmd);
    }

    @Test
    void csharpAndGoKeepOutputOptions() throws Exception {
        Collection<String> csharp = command("csharp", null, "base_namespace=Demo");
        assertTrue(csharp.contains("--csharp_out=out"), "cmd=" + csharp);
        assertTrue(csharp.contains("--csharp_opt=base_namespace=Demo"), "cmd=" + csharp);

        Collection<String> go = command("go", null, "paths=source_relative");
        assertTrue(go.contains("--go_out=out"), "cmd=" + go);
        assertTrue(go.contains("--go_opt=paths=source_relative"), "cmd=" + go);
    }

    @Test
    void jsKeepsOptionsInsideJsOut() throws Exception {
        Collection<String> cmd = command("js", null, "import_style=commonjs");
        assertTrue(cmd.contains("--js_out=import_style=commonjs:out"), "cmd=" + cmd);
        assertFalse(cmd.stream().anyMatch(arg -> arg.startsWith("--js_opt=")), "js 不应再拼 --js_opt，cmd=" + cmd);
    }

    @Test
    void blankOutputOptionsEmitsOnlyOutFlag() throws Exception {
        Collection<String> cmd = command("csharp", null, "  ");
        assertTrue(cmd.contains("--csharp_out=out"), "cmd=" + cmd);
        assertFalse(cmd.stream().anyMatch(arg -> arg.contains("_opt=")), "没有 outputOptions 时不应拼 --<type>_opt，cmd=" + cmd);
    }

    @Test
    void pluginPathBecomesPluginFlag() throws Exception {
        Collection<String> cmd = command("go", "C:/tools/protoc-gen-go.exe", null);
        assertTrue(cmd.contains("--plugin=protoc-gen-go=C:/tools/protoc-gen-go.exe"), "cmd=" + cmd);
        assertTrue(cmd.contains("--go_out=out"), "cmd=" + cmd);
    }

    @Test
    void absentPluginPathAddsNoPluginFlag() throws Exception {
        Collection<String> cmd = command("go", null, null);
        assertFalse(cmd.stream().anyMatch(arg -> arg.startsWith("--plugin=")), "cmd=" + cmd);
    }

    @Test
    void includeDirectoriesBecomeIncludeFlags() throws Exception {
        File includeDir = new File(tempDir, "includes");
        assertTrue(includeDir.mkdirs(), "failed to create " + includeDir);
        includeDirectories.add(includeDir);

        Collection<String> cmd = command("java", null, null);
        assertTrue(cmd.contains("-I" + includeDir.getPath()), "cmd=" + cmd);
        assertTrue(cmd.contains("-v" + PROTOC_VERSION), "cmd=" + cmd);
        assertTrue(cmd.contains(new File("demo/Demo.proto").toString()), "cmd=" + cmd);
    }

    @Test
    void missingIncludeDirectoryIsRejected() {
        includeDirectories.add(new File(tempDir, "not-exists"));
        assertThrows(PluginTaskException.class, () -> command("java", null, null));
    }

    @Test
    void includeDirectoriesComeBeforeFileParentByDefault() throws Exception {
        // 默认（includeDirectoriesFirst=true）与 1.6.0 一致：显式 include 目录拥有最高优先级
        File root = new File(tempDir, "protofiles");
        File dbDir = new File(root, "db");
        assertTrue(dbDir.mkdirs(), "failed to create " + dbDir);
        File protoFile = new File(dbDir, "Y.proto");
        includeDirectories.add(root);

        Collection<String> cmd = command(protoFile, "descriptor", null, null);
        int includeIndex = indexOfInclude(cmd, root.getAbsolutePath());
        int parentIndex = indexOfInclude(cmd, dbDir.getAbsolutePath());
        assertTrue(includeIndex >= 0 && parentIndex >= 0, "cmd=" + cmd);
        assertTrue(includeIndex < parentIndex, "默认顺序下 includeDirectories 应排在文件父目录之前，cmd=" + cmd);
    }

    @Test
    void includeDirectoriesComeAfterFileParentWhenNotFirst() throws Exception {
        // includeDirectoriesFirst=false：父目录先命中，规范名保持裸文件名；include 目录当兜底解析带前缀 import
        File root = new File(tempDir, "protofiles");
        File dbDir = new File(root, "db");
        assertTrue(dbDir.mkdirs(), "failed to create " + dbDir);
        File protoFile = new File(dbDir, "Y.proto");
        includeDirectories.add(root);
        includeDirectoriesFirst = false;

        Collection<String> cmd = command(protoFile, "descriptor", null, null);
        int includeIndex = indexOfInclude(cmd, root.getAbsolutePath());
        int parentIndex = indexOfInclude(cmd, dbDir.getAbsolutePath());
        assertTrue(includeIndex >= 0 && parentIndex >= 0, "cmd=" + cmd);
        assertTrue(parentIndex < includeIndex, "includeDirectoriesFirst=false 时父目录应在 includeDirectories 之前，cmd=" + cmd);
    }

    @Test
    void noIncludeDirectoriesKeepsTheOldSingleParentInclude() throws Exception {
        // 不配 includeDirectories 时命令形状与 1.6.0 完全一致：只有一条文件父目录 -I
        File root = new File(tempDir, "protofiles");
        File dbDir = new File(root, "db");
        assertTrue(dbDir.mkdirs(), "failed to create " + dbDir);
        File protoFile = new File(dbDir, "Y.proto");

        Collection<String> cmd = command(protoFile, "java", null, null);
        assertEquals(1, countInclude(cmd, dbDir.getAbsolutePath()), "cmd=" + cmd);
        assertEquals(1, cmd.stream().filter(arg -> arg.startsWith("-I")).count(), "只应有一条 -I，cmd=" + cmd);
    }

    @Test
    void missingIncludeDirectoryIsRejectedEvenWhenIncludeComesAfterParent() {
        includeDirectories.add(new File(tempDir, "not-exists"));
        includeDirectoriesFirst = false;
        assertThrows(PluginTaskException.class, () -> command("java", null, null));
    }
}
