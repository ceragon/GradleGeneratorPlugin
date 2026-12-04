package io.github.ceragon.protobuf.protoc.util;

import io.github.ceragon.util.PluginTaskException;
import org.apache.commons.io.FilenameUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;

public class FileUtil {
    public static File createTempDir(String name) throws PluginTaskException {
        try {
            File tmpDir = Files.createTempDirectory(name).toFile();
            tmpDir.deleteOnExit();
            return tmpDir;
        } catch (IOException e) {
            throw new PluginTaskException("Error creating temporary directory: " + name, e);
        }
    }

    public static void streamCopy(InputStream in, OutputStream out) throws IOException {
        int read = 0;
        byte[] buf = new byte[4096];
        while ((read = in.read(buf)) > 0) out.write(buf, 0, read);
    }

    public static void deleteOnExitRecursive(File dir) {
        dir.deleteOnExit();
        for (File f : dir.listFiles()) {
            f.deleteOnExit();
            if (f.isDirectory()) deleteOnExitRecursive(f);
        }
    }
    public static boolean nameFilter(List<String> matches, String targetName) {
        if (matches == null || matches.isEmpty()) {
            return true;
        }
        return matches.stream().anyMatch(targetName::matches);
    }

    /**
     * 取 proto 文件名的主名：去掉目录前缀和 .proto 后缀。
     * "ProtoLogin.proto" -> "ProtoLogin"
     * "net/ProtoLogin.proto" -> "ProtoLogin"
     *
     * @param protoFileName proto 文件名，可能带目录前缀
     * @return 去掉目录和扩展名后的文件名
     */
    public static String protoNameOf(String protoFileName) {
        return FilenameUtils.getBaseName(protoFileName);
    }

    /**
     * 把路径统一成 '/' 分隔，便于用同一个正则跨平台匹配。
     */
    public static String normalizePath(String path) {
        return path.replace('\\', '/');
    }

    /**
     * 取 proto 文件相对输入根的路径，统一用 '/' 分隔：
     * 根是 protofiles、文件是 protofiles/cs/X.proto 时返回 "cs/X.proto"，扁平文件返回 "X.proto"。
     * 文件不在根下（理论上不该发生）时退回规范化后的绝对路径。
     *
     * @param root 输入根目录
     * @param file proto 文件
     * @return 相对输入根、以 '/' 分隔的路径
     */
    public static String relativePathOf(File root, File file) {
        String rootPath = normalizePath(root.getAbsolutePath());
        if (rootPath.endsWith("/")) {
            rootPath = rootPath.substring(0, rootPath.length() - 1);
        }
        String filePath = normalizePath(file.getAbsolutePath());
        if (filePath.equals(rootPath)) {
            return file.getName();
        }
        if (filePath.startsWith(rootPath + "/")) {
            return filePath.substring(rootPath.length() + 1);
        }
        return filePath;
    }

    /**
     * 按“相对输入根的路径”过滤，语义与 {@link #nameFilter(List, String)} 一致：
     * 正则按全匹配生效，数组中任意一个命中即通过；为空时匹配全部。
     *
     * @param matches      路径正则列表
     * @param relativePath 相对输入根、以 '/' 分隔的路径
     * @return 是否通过过滤
     */
    public static boolean pathFilter(List<String> matches, String relativePath) {
        return nameFilter(matches, relativePath);
    }
}
