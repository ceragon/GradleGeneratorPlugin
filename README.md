# GradleGeneratorPlugin

gradle generator plugin 是一个使用java语言编写的gradle插件。 你可以用它完成protobuf的代码生成，相较于protobuf官方的protoc工具，具有跨平台运行、额外代码生成等特性。

## 功能

1. 通过定义的proto文件，生成不同语言的protobuf官方代码
2. 通过编写模板文件，实现生成proto的衍生代码，例如某个消息的处理类

## 快速上手

用于生成官方的 protobuf 代码

1. 点击下载基础文件目录 [proto-simple.zip](https://github.com/ceragon/GradleGeneratorPlugin/releases/download/v1.1/proto-simple.zip)
2. 解压到某个目录
3. 在目录的 protofiles 目录中添加自定义的 proto 文件
4. 执行 proto-build.bat 或者 proto-build.sh
5. 最后在build 目录的 generated-sources 目录中可以看到生成的 protobuf 的 java 文件

## 使用方法

工具提供两种使用方式，一种是独立方式，另外一种是作为gradle工程的插件使用方式

### 独立方式

1. 下载基础文件目录 [proto-full.zip](https://github.com/ceragon/GradleGeneratorPlugin/releases/download/v1.1/proto-full.zip)
2. 解压到某个目录
3. 在目录的 protofiles 目录中添加自定义的 proto 文件
4. 执行 proto-build.bat 或者 proto-build.sh
5. 最后在build 目录的 generated-sources 目录中可以看到生成的 protobuf 的 java 文件

### 作为 gradle 工程的插件

1. 在build.gradle 中添加插件配置

> 更多配置方式可查看此工程的 [gradle官方插件仓库](https://plugins.gradle.org/plugin/io.github.ceragon.proto)

```groovy
plugins {
    id "io.github.ceragon.proto" version "1.3"
}
```

### 生成配置里的占位符与过滤

`targetFile` 支持以下占位符，大小写三种写法都能用（例如 `${MsgName}`、`${msgname}`、`${MSGNAME}`）：

| 占位符 | 用于 | 取值 |
| --- | --- | --- |
| `${MsgName}` | `everyMsgBuilds` | message 名 |
| `${EnumName}` | `everyEnumBuilds` | 枚举名 |
| `${ProtoName}` | `everyProtoBuilds` | proto 文件名去掉目录和 `.proto` 后缀，`net/ProtoLogin.proto` → `ProtoLogin` |

`everyMsgBuilds`、`everyProtoBuilds`、`everyEnumBuilds` 都可以用正则做过滤，正则按**全匹配**生效：

- `protoNameMatch`：按 proto 的**规范名**过滤。规范名是 proto 相对 `-I` 的路径，可能带目录前缀（如 `net/ProtoLogin.proto`），具体形式受 `includeDirectoriesFirst` 影响；写成不含目录的裸文件名时只有规范名恰好是裸名才命中
- `msgNameMatch`：`everyMsgBuilds` 里按 message 名过滤；`everyProtoBuilds` 里表示「该 proto 至少包含一个匹配的 message 才生成代码」，只看顶层 message
- `enumNameMatch`：按枚举名过滤

`everyProtoBuilds` 会为每个命中的 proto 渲染一次模板，但**不会自动区分文件名**：`targetFile` 里不带 `${ProtoName}` 时多次渲染都写同一个路径（`overwrite` 为 true 只剩最后一个，为 false 只剩第一个）。想让一个 proto 产出一个文件，必须显式带上占位符：

```groovy
proto {
    everyProtoBuilds {
        perProto {
            vmFile = "ProtoMeta.vm"
            targetFile = baseDir('build/proto-meta/${ProtoName}.txt')
            msgNameMatch = [".*Request"]
        }
    }
}
```

注意 `targetFile` 里的占位符必须写在**单引号**字符串里，双引号会被 Groovy 在配置阶段当作变量插值。不同目录下的同名 proto 会得到相同的 `${ProtoName}`，仍然会互相覆盖。

### 输出目标（outputTargets）的插件路径、文件过滤、路径过滤与 include 目录

`outputTargets` 的每个目标支持 `pluginPath`、`protoNameMatch`、`protoPathMatch`，`proto` 扩展本身支持 `includeDirectories` 与 `includeDirectoriesFirst`：

- `pluginPath`：给当前 `type` 指定自定义的 protoc 插件可执行文件，等价于 protoc 的 `--plugin=protoc-gen-<type>=<path>`（例如 `type = 'go'` 时指向 `protoc-gen-go`）；不配置时按 protoc 的默认规则在 `PATH` 里查找
- `protoNameMatch`：按 proto **文件名**过滤，正则按全匹配生效，匹配的是带 `.proto` 后缀的文件名（不含目录）；不配置或为空时匹配全部
- `protoPathMatch`：按 proto **相对输入根的路径**过滤，正则按全匹配生效，路径统一用 `/` 分隔（输入根是 `protofiles` 时，`protofiles/cs/Public.proto` 的相对路径是 `cs/Public.proto`）；与 `protoNameMatch` 同时配置时两个条件都要命中；不配置或为空时匹配全部
- `includeDirectories`（写在 `proto` 上）：追加 protoc 的 `-I` 目录，相对路径按项目根目录解析。它是唯一的 `-I` 来源：想让 `import "cs/Public.proto"` 这种带目录前缀的写法可用，把扫描根也写进来即可（例如 `includeDirectories = [baseDir('protofiles')]`）
- `includeDirectoriesFirst`（写在 `proto` 上，默认 `true`）：`includeDirectories` 在 `-I` 里的位置。`true` 时排在每个文件自己的父目录之前，与旧版本一致，规范名带目录前缀（`cs/Public.proto`）；`false` 时排在父目录之后，规范名保持裸文件名（`Public.proto`），`paths=source_relative` 之类的产物也不会落到子目录里。设为 `false` 之前务必读下面两个前提

**`includeDirectoriesFirst = false` 的两个前提**（这两条都不会被当成配置错误：一条报得很难懂，一条干脆不报）：

1. **扫描树内不能有跨目录的带前缀 import。** 父目录排在前面时，同一个文件会同时拥有 `X.proto` 和 `cs/X.proto` 两个规范名，整树编译（内部 temp-descriptor，每次构建都会跑一遍）会以 `already defined` 失败。构建被拒时日志会打印 `-I` 顺序提示，引导改回 `true`。只有全部 proto 都在同一层、或 import 都不带目录前缀时，`false` 才可用。
2. **规范名变化会静默影响模板过滤。** `everyProtoBuilds` / `everyMsgBuilds` / `everyEnumBuilds` 的 `protoNameMatch` 匹配的正是规范名：`true` 时是 `nested/Z.proto`，`false` 时是 `Z.proto`。关掉开关后，按带目录前缀写的正则不再命中，产物**静默少生成**（构建成功、没有警告）。切换开关时请同步检查这几处配置。

`outputBigDescriptors` 目前只支持 `protoNameMatch`，没有 `protoPathMatch`；需要按目录筛 descriptor 时改用 `outputTargets` + `type = 'descriptor'`。

`outputOptions` 现在对所有语言都生效：非 `js` 类型会拼成 `--<type>_opt=<outputOptions>`（此前只有 `go`、`csharp` 会拼，其它类型配置了也被静默丢弃），`js` 仍按 protoc 的约定写进 `--js_out=<outputOptions>:<outputDirectory>`。

```groovy
proto {
    // 扫描根也当成 -I，import 才能写带目录前缀的形式；不写的话行为和以前一样（只有文件自己的父目录）
    includeDirectories = [baseDir('protofiles')]
    // 想让规范名保持裸文件名（产物不落子目录）时设为 false；
    // 但扫描树内存在 import "cs/X.proto" 这类跨目录带前缀 import 时不能用 false，整树编译会 already defined 失败，所以示例保持默认
    includeDirectoriesFirst = true

    outputTargets {
        goServer {
            type = 'go'
            pluginPath = 'C:/tools/protoc-gen-go.exe'
            outputDirectory = baseDir('build/gen/go')
            outputOptions = 'paths=source_relative'
            protoNameMatch = ['.*Protocol.*']
        }

        // 只处理 protofiles/db/ 下的 proto，不再靠文件名正则去凑
        dbOnly {
            type = 'go'
            pluginPath = 'C:/tools/protoc-gen-go.exe'
            outputDirectory = baseDir('build/gen/go-db')
            outputOptions = 'paths=source_relative'
            protoPathMatch = ['db/.*']
        }
    }
}
```
