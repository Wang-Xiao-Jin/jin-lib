# 尽的 LIB · Jin Lib

1.1.0 为 Minecraft Java 模组提供**刚体与软体模拟、彩色深度补光、手持渲染和骑乘相机接口**。共用源码，按游戏版本编译。没有自动注册的实体、物品、Mixin、网络包或全局事件。宿主可以只用其中一个模块，玩家只需安装已内嵌本库的宿主。

| 游戏 | 目录 | 工具链 | 加载器 |
| --- | --- | --- | --- |
| 1.20.1 | [forge-1.20.1](forge-1.20.1) | JDK 17 · Gradle 9.8.2 | Forge 47.4.29 |
| 1.21.1 | [neoforge-1.21.1](neoforge-1.21.1) | JDK 21 · Gradle 9.2.1 | NeoForge 21.1.268 |
| 26.1.2 | [neoforge-26.1.2](neoforge-26.1.2) | JDK 25 · Gradle 9.2.1 | NeoForge 26.1.2.130 |

## 从这里开始

1. [构建与 JarJar](docs/integration.md) 介绍源码接入、开发与发布映射、产物核验和升级。
2. [光照](docs/lighting.md) 介绍点光、光束、射灯、世界渲染阶段、曝光和故障定位。参考 [Lamp.java](examples/java/demo/Lamp.java)。
3. [物理](docs/physics.md) 介绍旋转盒、时序、接触点、惯量、休眠和爆炸场。参考 [Crate.java](examples/java/demo/Crate.java)。
4. [独立物理世界](docs/world.md) 介绍固定步、碰撞层、关节、软体、射线与贴面。参考 [Playground.java](examples/java/demo/Playground.java)。
5. [手持与相机](docs/held.md) 介绍模型回调、视角切换和粒子定位。参考 [HandLamp.java](examples/java/demo/HandLamp.java)。
6. [四端选型](docs/platforms.md) 对照 [尽的网易 Lib](https://github.com/Wang-Xiao-Jin/jin-netease-lib)，提供独立的 ModSDK 接入与验收步骤。
7. [AI Skill](skills/jin-lib/SKILL.md) 可复制到支持 SKILL.md 的项目技能目录，按实际目标选择入口。

在仓库根使用对应版本的 Gradle。示例中的 `gradle` 也可以换成对应游戏工程的 Gradle Wrapper 绝对路径。

```sh
gradle -p neoforge-1.21.1 build
```

`build` 编译示例并运行 `verifyLibrary`。输出在对应目录的 `build/libs`。库不包含游戏文件、模组美术、游戏客户端或存档。接口使用 Mojang 映射的 Minecraft 类型，跨版本请重新编译。

## 许可与来源

采用 [MIT](LICENSE)。允许使用、修改、再分发和商业使用。分发副本或实质性部分时请保留版权及许可声明。构建会把许可证放入 JAR 的 `META-INF/LICENSE`。

物理代码源自 [CTNStudio/YearEcho](https://github.com/CTNStudio/YearEcho) 的 MIT 源码。场景光照移植自 [jin-netease-lib](https://github.com/Wang-Xiao-Jin/jin-netease-lib) 的 MIT 着色器与光源模型。Minecraft、Forge、NeoForge、LWJGL 及第三方模组各自遵循其许可。社区项目，与 Mojang 和网易无隶属关系。
