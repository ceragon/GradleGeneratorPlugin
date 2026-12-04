package io.github.ceragon.protobuf.protoc.util;

import io.github.ceragon.PluginContext;
import io.github.ceragon.protobuf.constant.ContextKey;
import io.github.ceragon.protobuf.extension.OutputBigDescriptor;
import io.github.ceragon.protobuf.extension.OutputTarget;
import io.github.ceragon.util.BuildContext;
import io.github.ceragon.util.FileFilter;
import io.github.ceragon.util.PluginTaskException;
import com.github.os72.protocjar.Protoc;
import io.github.ceragon.util.StringUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.filefilter.TrueFileFilter;
import org.apache.commons.io.output.TeeOutputStream;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

public class OutputTargetUtil {
    public static void initTarget(final OutputTarget target) {
//        target.setAddSources(target.getAddSources().toLowerCase().trim());
//        if ("true".equals(target.getAddSources())) target.setAddSources("main");

        if (target.getOutputDirectory() == null) {
            String subdir = "generated-sources";
            String taskName = target.getName();
            String path = PluginContext.project().getBuildDir().getPath() + File.separator + subdir + File.separator;
            if (taskName != null) {
                path += taskName;
            }
            target.setOutputDirectory(path);
        }

//        if (target.getOutputDirectorySuffix() != null) {
//            target.setOutputDirectory(new File(target.getOutputDirectory(),
//                    target.getOutputDirectorySuffix()).getPath());
//        }
    }

    public static void preprocessTarget(OutputTarget target) throws PluginTaskException {
        File f = new File(target.getOutputDirectory());
        if (!f.exists()) {
            PluginContext.log().quiet(f + " does not exist. Creating...");
            f.mkdirs();
        }

        if (target.isCleanOutputFolder()) {
            try {
                PluginContext.log().quiet("Cleaning " + f);
                FileUtils.cleanDirectory(f);
            } catch (IOException e) {
                PluginContext.log().error(e.getMessage(), e);
            }
        }
    }

    public static void preprocessDescriptor(OutputBigDescriptor descriptor) throws PluginTaskException {
        if (StringUtils.isEmpty(descriptor.getOutputFile())) {
            throw new PluginTaskException("the descriptor file path is empty,name={}" + descriptor.getName());
        }
        File f = new File(descriptor.getOutputFile());
        File parentDir = f.getParentFile();
        if (!parentDir.exists()) {
            PluginContext.log().quiet(parentDir + " does not exist. Creating...");
            parentDir.mkdirs();
        }
    }

    public static void processTarget(String protocCommand, final List<String> inputDirectoryList,
                                     final List<File> includeDirectoryList, final boolean includeDirectoriesFirst,
                                     final OutputTarget target) throws PluginTaskException {
        BuildContext context = PluginContext.buildContext();
        final String extension = context.getValue(ContextKey.PROTO_EXTENSION);
        final String protocVersion = context.getValue(ContextKey.PROTOC_VERSION);
        boolean shaded = false;
        String targetType = target.getType();
        if (targetType.equals("java-shaded") || targetType.equals("java_shaded")) {
            targetType = "java";
            shaded = true;
        }

        // 两个开关都为 false 时整个 target 不会生成任何文件：提前判定，一个 target 只提示一条 WARN。
        // 原先是在 proto 循环里逐个打印 "Not changed <file>"，那句文案来自 2021 年，容易被误读成
        // “文件内容没变”，其实是因为整个 target 被跳过了。这里只改日志，生成结果不变。
        boolean skipAll = !target.isCleanOutputFolder() && !target.isOverwriteOutputFile();
        if (skipAll) {
            PluginContext.log().warn("outputTarget '" + target.getName()
                    + "' is skipped: cleanOutputFolder and overwriteOutputFile are both false, so no proto file is generated");
        }

        FileFilter fileFilter = new FileFilter(extension);
        for (String input : inputDirectoryList) {
            if (input == null) continue;
            File inputFile = new File(input);
            if (inputFile.exists() && inputFile.isDirectory()) {
                Collection<File> protoFiles = FileUtils.listFiles(inputFile, fileFilter, TrueFileFilter.INSTANCE);
                for (File protoFile : protoFiles) {
                    if (skipAll) continue;
                    if (!FileUtil.nameFilter(target.getProtoNameMatch(), protoFile.getName())) {
                        continue;
                    }
                    if (!FileUtil.pathFilter(target.getProtoPathMatch(),
                            FileUtil.relativePathOf(inputFile, protoFile))) {
                        continue;
                    }
                    processFile(includeDirectoryList, includeDirectoriesFirst, protocCommand, protoFile,
                            targetType, target.getPluginPath(), target.getOutputDirectory(), target.getOutputOptions());
                }
            } else {
                if (inputFile.exists()) PluginContext.log().quiet(input + " is not a directory");
                else PluginContext.log().quiet(input + " does not exist");
            }
        }

        if (shaded) {
            try {
                PluginContext.log().quiet("    Shading (version " + protocVersion + "): " + target.getOutputDirectory());
                Protoc.doShading(new File(target.getOutputDirectory()), protocVersion);
            } catch (IOException e) {
                throw new PluginTaskException("Error occurred during shading", e);
            }
        }
    }

    private static void processFile(final List<File> includeDirectories, final boolean includeDirectoriesFirst,
                                    final String protocCommand, final File file, final String type,
                                    final String pluginPath, final String outputDir,
                                    final String outputOptions) throws PluginTaskException {
        PluginContext.log().quiet("    Processing (" + type + "): " + file.getName());

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            TeeOutputStream outTee = new TeeOutputStream(System.out, out);
            TeeOutputStream errTee = new TeeOutputStream(System.err, err);

            int ret = 0;
            Collection<String> cmd = buildCommand(includeDirectories, includeDirectoriesFirst, file,
                    type, pluginPath, outputDir, outputOptions);
            if (protocCommand == null) ret = Protoc.runProtoc(cmd.toArray(new String[0]), outTee, errTee);
            else ret = Protoc.runProtoc(protocCommand, Arrays.asList(cmd.toArray(new String[0])), outTee, errTee);

            // add eclipse m2e warnings/errors
//            String errStr = err.toString();
//            if (!StringUtils.isEmpty(errStr)) {
//                int severity = (ret != 0) ? BuildContext.SEVERITY_ERROR : BuildContext.SEVERITY_WARNING;
//                String[] lines = errStr.split("\\n", -1);
//                for (String line : lines) {
//                    int lineNum = 0;
//                    int colNum = 0;
//                    String msg = line;
//                    if (line.contains(file.getName())) {
//                        String[] parts = line.split(":", 4);
//                        if (parts.length == 4) {
//                            try {
//                                lineNum = Integer.parseInt(parts[1]);
//                                colNum = Integer.parseInt(parts[2]);
//                                msg = parts[3];
//                            } catch (Exception e) {
//                                log.warn("Failed to parse protoc warning/error for " + file);
//                            }
//                        }
//                    }
//                    context.addMessage(file, lineNum, colNum, msg, severity, null);
//                }
//            }

            if (ret != 0) throw new PluginTaskException("protoc-jar failed for " + file + ". Exit code " + ret);
        } catch (InterruptedException e) {
            throw new PluginTaskException("Interrupted", e);
        } catch (IOException e) {
            throw new PluginTaskException("Unable to execute protoc-jar for " + file, e);
        }
    }

    // 包内可见，便于单测直接校验命令拼装
    static Collection<String> buildCommand(List<File> includeDirectories, boolean includeDirectoriesFirst, File file,
                                            String type, String pluginPath, String outputDir,
                                            String outputOptions) throws PluginTaskException {
        BuildContext context = PluginContext.buildContext();
        final String version = context.getValue(ContextKey.PROTOC_VERSION);
        final boolean includeImports = context.getValue(ContextKey.INCLUDE_IMPORTS);
        Collection<String> cmd = new ArrayList<String>();
        // -I 顺序决定规范名：includeDirectories 在前时它先命中（默认，与旧版本一致）；
        // 放到文件父目录之后时父目录先命中，规范名保持裸文件名，带前缀 import 仍由 includeDirectories 兜住。
        if (includeDirectoriesFirst) {
            populateIncludes(includeDirectories, cmd);
            cmd.add("-I" + file.getParentFile().getAbsolutePath());
        } else {
            cmd.add("-I" + file.getParentFile().getAbsolutePath());
            populateIncludes(includeDirectories, cmd);
        }
        if ("descriptor".equals(type)) {
            File outFile = new File(outputDir, file.getName());
            cmd.add("--descriptor_set_out=" + FilenameUtils.removeExtension(outFile.toString()) + ".desc");
            if (includeImports) {
                cmd.add("--include_imports");
            }
            if (outputOptions != null) {
                for (String arg : outputOptions.split("\\s+")) cmd.add(arg);
            }
        } else {
            buildOutputOptions(type, outputOptions, outputDir, cmd);

            if (pluginPath != null) {
                PluginContext.log().quiet("    Plugin path: " + pluginPath);
                cmd.add("--plugin=protoc-gen-" + type + "=" + pluginPath);
            }
        }
        cmd.add(file.toString());
        if (version != null) cmd.add("-v" + version);
        return cmd;
    }

    private static void buildOutputOptions(String type, String outputOptions, String outputDir, Collection<String> cmd) {
        if (StringUtils.isBlank(outputOptions)) {
            cmd.add("--" + type + "_out=" + outputDir);
            return;
        }
        if ("js".equals(type)) {
            // js 的选项（import_style 等）按 protoc 的约定写在 --js_out 里
            cmd.add("--" + type + "_out=" + outputOptions + ":" + outputDir);
        } else {
            cmd.add("--" + type + "_out=" + outputDir);
            cmd.add("--" + type + "_opt=" + outputOptions);
        }
    }

    private static void populateIncludes(List<File> includeDirectories, Collection<String> args) throws PluginTaskException {
        for (File include : includeDirectories) {
            if (!include.exists())
                throw new PluginTaskException("Include path '" + include.getPath() + "' does not exist");
            if (!include.isDirectory())
                throw new PluginTaskException("Include path '" + include.getPath() + "' is not a directory");
            args.add("-I" + include.getPath());
        }
    }

    public static void processDescriptor(String protocCommand, List<File> inputFileList,
                                         List<File> includeDirectories, List<File> inputDirectories,
                                         boolean includeDirectoriesFirst, OutputBigDescriptor descriptor) throws PluginTaskException {
        PluginContext.log().quiet("    Processing (big descriptor): " + inputFileList.toString());

        int ret = runDescriptor(protocCommand, inputFileList, includeDirectories, includeDirectoriesFirst, descriptor);

        if (ret != 0) {
            // 整棵树一次编译时，如果某个 proto 用带目录前缀的 import 引用了另一个输入文件，而 includeDirectories
            // 排在文件父目录之后，同一个文件会被映射成两个规范名（X.proto 和 cs/X.proto），protoc 直接报
            // already defined。这种布局只有 includeDirectories 在前才成立。这里不自动切换顺序：换顺序会把
            // 描述符规范名改成带目录前缀，everyProtoBuilds/everyMsgBuilds/everyEnumBuilds 是按规范名匹配的，
            // 会静默漏生成，所以只报错并把选择权交给用户。
            String hint = "";
            if (!includeDirectoriesFirst && containsInputDirectory(includeDirectories, inputDirectories)) {
                hint = ". 如果 proto 用带目录前缀的 import 引用了另一个输入文件（例如 import \"cs/X.proto\"），"
                        + "请设置 proto.includeDirectoriesFirst = true；注意它会让描述符规范名变成带目录前缀，"
                        + "everyProtoBuilds 等按规范名写的 protoNameMatch 需要一起调整";
            }
            throw new PluginTaskException("protoc-jar failed for " + descriptor.getName()
                    + ". Exit code " + ret + hint);
        }
    }

    private static int runDescriptor(String protocCommand, List<File> inputFileList,
                                     List<File> includeDirectories, boolean includeDirectoriesFirst,
                                     OutputBigDescriptor descriptor) throws PluginTaskException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            TeeOutputStream outTee = new TeeOutputStream(System.out, out);
            TeeOutputStream errTee = new TeeOutputStream(System.err, err);

            Collection<String> cmd = buildCommand(includeDirectories, includeDirectoriesFirst,
                    inputFileList, descriptor.getOutputFile(), descriptor.getOutputOptions(),
                    descriptor.isIncludeImports(), descriptor.isIncludeSourceInfo());
            if (protocCommand == null) return Protoc.runProtoc(cmd.toArray(new String[0]), outTee, errTee);
            return Protoc.runProtoc(protocCommand, Arrays.asList(cmd.toArray(new String[0])), outTee, errTee);
        } catch (InterruptedException e) {
            throw new PluginTaskException("Interrupted", e);
        } catch (IOException e) {
            throw new PluginTaskException("Unable to execute protoc-jar for " + descriptor.getName(), e);
        }
    }

    /**
     * includeDirectories 里是否包含某个扫描根：只有这种情况，「父目录优先」的 -I 才会让同一个文件出现两个规范名，
     * 才值得在失败提示里引导用户打开 includeDirectoriesFirst。
     */
    private static boolean containsInputDirectory(List<File> includeDirectories, List<File> inputDirectories) {
        if (includeDirectories == null || inputDirectories == null) {
            return false;
        }
        for (File includeDirectory : includeDirectories) {
            if (includeDirectory == null) {
                continue;
            }
            String includePath = FileUtil.normalizePath(includeDirectory.getAbsoluteFile().getPath());
            for (File inputDirectory : inputDirectories) {
                if (inputDirectory == null) {
                    continue;
                }
                String inputPath = FileUtil.normalizePath(inputDirectory.getAbsoluteFile().getPath());
                if (includePath.equals(inputPath)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Collection<String> buildCommand(List<File> includeDirectories, boolean includeDirectoriesFirst,
                                                   List<File> includeFileList, String outputFile,
                                                   String outputOptions, boolean includeImports,
                                                   boolean includeSourceInfo) throws PluginTaskException {
        BuildContext context = PluginContext.buildContext();
        final String version = context.getValue(ContextKey.PROTOC_VERSION);
        Collection<String> cmd = new ArrayList<>();
        // 与单文件编译同一套顺序规则；整树编译时顺序必须对所有输入文件一致，否则会出现两个规范名。
        if (includeDirectoriesFirst) {
            populateIncludes(includeDirectories, cmd);
        }
        includeFileList.stream()
                .map(file -> file.getParentFile().getPath())
                .distinct()
                .forEach(path -> cmd.add("-I" + path));
        if (!includeDirectoriesFirst) {
            populateIncludes(includeDirectories, cmd);
        }

        cmd.add("--descriptor_set_out=" + outputFile);
        if (includeImports) {
            cmd.add("--include_imports");
        }
        if (includeSourceInfo) {
            cmd.add("--include_source_info");
        }
        if (outputOptions != null) {
            cmd.addAll(Arrays.asList(outputOptions.split("\\s+")));
        }
        includeFileList.forEach(file -> cmd.add(file.getPath()));
        if (version != null) cmd.add("-v" + version);
        return cmd;
    }
}
