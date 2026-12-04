package io.github.ceragon.protobuf.protoc.util;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileUtilTest {

    @Test
    void protoNameOfSimple() {
        assertEquals("ProtoLogin", FileUtil.protoNameOf("ProtoLogin.proto"));
    }

    @Test
    void protoNameOfSubDirForwardSlash() {
        assertEquals("ProtoLogin", FileUtil.protoNameOf("net/ProtoLogin.proto"));
    }

    @Test
    void protoNameOfSubDirBackSlash() {
        assertEquals("ProtoLogin", FileUtil.protoNameOf("net\\ProtoLogin.proto"));
    }

    @Test
    void protoNameOfOnlyLastExtensionRemoved() {
        assertEquals("a.b", FileUtil.protoNameOf("a.b.proto"));
    }

    @Test
    void protoNameOfNoExtension() {
        assertEquals("NoSuffix", FileUtil.protoNameOf("NoSuffix"));
    }

    @Test
    void nameFilterMatchAllWhenEmpty() {
        assertTrue(FileUtil.nameFilter(null, "Any.proto"));
        assertTrue(FileUtil.nameFilter(Collections.emptyList(), "Any.proto"));
    }

    @Test
    void nameFilterIsFullMatchRegex() {
        assertTrue(FileUtil.nameFilter(Arrays.asList(".*ProtoLogin\\.proto"), "net/ProtoLogin.proto"));
        assertFalse(FileUtil.nameFilter(Arrays.asList("ProtoLogin\\.proto"), "net/ProtoLogin.proto"));
    }

    @Test
    void relativePathOfNestedFile() {
        File root = new File("root/protofiles");
        File file = new File(root, "cs/X.proto");
        assertEquals("cs/X.proto", FileUtil.relativePathOf(root, file));
    }

    @Test
    void relativePathOfFlatFile() {
        File root = new File("root/protofiles");
        File file = new File(root, "Alpha.proto");
        assertEquals("Alpha.proto", FileUtil.relativePathOf(root, file));
    }

    @Test
    void relativePathOfDeepNestedFileUsesForwardSlash() {
        File root = new File("root/protofiles");
        File file = new File(new File(root, "cs"), "sub/X.proto");
        assertEquals("cs/sub/X.proto", FileUtil.relativePathOf(root, file));
    }

    @Test
    void pathFilterMatchAllWhenEmpty() {
        assertTrue(FileUtil.pathFilter(null, "cs/X.proto"));
        assertTrue(FileUtil.pathFilter(Collections.emptyList(), "cs/X.proto"));
    }

    @Test
    void pathFilterIsFullMatchRegexOnRelativePath() {
        assertTrue(FileUtil.pathFilter(Arrays.asList("cs/.*"), "cs/X.proto"));
        // 相对路径包含目录，所以按文件名写的正则不命中
        assertFalse(FileUtil.pathFilter(Arrays.asList("X\\.proto"), "cs/X.proto"));
        // 全匹配：只写目录名不算命中
        assertFalse(FileUtil.pathFilter(Arrays.asList("cs"), "cs/X.proto"));
    }
}
