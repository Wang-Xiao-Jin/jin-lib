# 从源码到内嵌 JAR

## 目录与版本

将宿主和本仓库放在同一级目录。用 Git 固定经过验证的提交。每个版本目录都是独立 Gradle 构建，三个目录共用 `src/main`、`examples/java`、`common.gradle` 和 `version.txt`。不要同时向宿主复制库的 Java 源码。

```text
workspace/
  my-mod/
    settings.gradle
    build.gradle
  jin-lib/
    gradle/embed.gradle
    neoforge-1.21.1/
```

在宿主 `settings.gradle` 的插件声明之后加入以下代码。替换目录名即可切换到 `forge-1.20.1` 或 `neoforge-26.1.2`。

```groovy
def jinLibDir = providers.gradleProperty('jinLibDir').getOrElse('../jin-lib')
includeBuild(file(jinLibDir).toPath().resolve('neoforge-1.21.1').toFile()) {
    name = 'jin-lib'
}
```

在宿主 `build.gradle` 末尾应用脚本。Forge 先配置好 `renameJar` 和 SRG 映射。

```groovy
apply from: new File(gradle.includedBuild('jin-lib').projectDir.parentFile, 'gradle/embed.gradle')
```

其他目录结构可传 `-PjinLibDir=/path/to/jin-lib`。在 CI 中检出同一个提交，传入对应相对路径。脚本会执行库中的构建逻辑，只使用审核过的来源。

## 开发与打包

| 阶段 | Forge 1.20.1 | NeoForge 两版 |
| --- | --- | --- |
| 编译与 runClient | Mojang 命名的 `-dev.jar` | 当前版本正式 JAR |
| 发行 | `renameJar` 产生的 SRG JAR | 当前版本正式 JAR |
| 校验 | 宿主 `renameJar` 输出 | 宿主 `jar` 输出 |

```sh
./gradlew :jin-lib:verifyLibrary verifyJinLib
./gradlew build
```

宿主 `check` 包含 `verifyJinLib`。检查 `META-INF/jarjar/metadata.json` 中的标识、版本区间和路径，确认只存在一份描述文件、内嵌字节与库的正式 JAR 一致，顶层没有散落的库类。该检查不启动游戏。

**已有其他内嵌依赖的模组**应将本库作为同一份 JarJar 描述文件的一项。随附脚本针对只有本库的宿主，发现重复描述文件时会报错。各宿主保持相同的 group、artifact 和模块名，不能给内嵌副本另起包名。为避免双重订阅，每个宿主仅注册自己的世界与渲染事件。

## 升级与排查

- 命名空间为 `io.github.wangxiaojin.jinlib`。模块名保持稳定，依赖标识按游戏版本分开。1.x 的区间下限为构建时的库版本，上限为 2.0.0，不含上限。
- 找不到 included build 时先核对 `jinLibDir` **指向仓库根目录**。离线首次构建缺少游戏依赖时需在获准的网络环境预热缓存。
- 仅 Forge 发行包出现 NoSuchMethodError 时，检查是否误嵌 `-dev.jar`。仅专用服务器启动失败时，查公共入口是否引用了宿主的客户端类。
- 变更共享源码后在三套工具链各执行 `build`，更新宿主引用，检查开发客户端、专用服务器及成品内嵌包。切换世界时清空每个宿主持有的光源与缓存。
