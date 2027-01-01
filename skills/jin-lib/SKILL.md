---
name: jin-lib
description: 接入或维护尽的 LIB、jin-lib、尽的网易 Lib。用于 Minecraft Forge 1.20.1、NeoForge 1.21.1 与 26.1.2 的 JarJar、碰撞与关节、软体、彩色深度补光、像素网格、手持与骑乘相机，以及网易 ModSDK 物理与光照接入。纯美术、一般光影包设置和无关模组不加载。
---

# 尽的 LIB

先看宿主引用、实际游戏版本与加载器，再看锁定的库提交。仓库入口为 [Java](https://github.com/Wang-Xiao-Jin/jin-lib) 和 [网易](https://github.com/Wang-Xiao-Jin/jin-netease-lib)。有本地源码优先查对应修订。查单个入口与使用点，避免整仓读取。

## Java 三版

- 依赖按 [构建与 JarJar](https://github.com/Wang-Xiao-Jin/jin-lib/blob/main/docs/integration.md) 接入。核对 included build 目录、生产 JAR、元数据和重复依赖。Forge 开发态使用 dev，发行态必须用 SRG。
- 动态光查 [场景深度补光](https://github.com/Wang-Xiao-Jin/jin-lib/blob/main/docs/lighting.md) 与 examples/java/demo/Lamp.java。每个世界按稳定 owner 更新，按版本选择实体批次提交后的绘制阶段、相机相对矩阵和深度范围。不要把场景补光换成方块发光值。单独验证无光、两种颜色、到期和退出。保留粒子光晕各自的开关。
- 物理查 [物理内核](https://github.com/Wang-Xiao-Jin/jin-lib/blob/main/docs/physics.md) 与 examples/java/demo/Crate.java。核实半尺寸、旋转轴、单位、接触法线、休眠支撑和爆炸场复用。实体注册、权限、游戏规则、网络和调度归宿主。
- 使用 Java 1.1.0 前核实本地 version.txt 和宿主锁定的提交。[World](https://github.com/Wang-Xiao-Jin/jin-lib/blob/main/docs/world.md) 用秒与弧度，旧 BlastField 用游戏刻和度。已有运动循环只借用查询。独立 World 每维度只推进一次。试验双体旋转、单侧响应、触发器、关节断裂、软体钉点和贴面阻挡。参考 examples/java/demo/Playground.java。
- 光照按需选择 Daylight 或宿主曝光。PixelGrid 默认关闭，核对网格锚点、相机移动与禁用恢复。FrameWriter 是参数出口，需由宿主实现目标后端。
- [手持与相机](https://github.com/Wang-Xiao-Jin/jin-lib/blob/main/docs/held.md) 查 HeldItem、HeldPose、HeldParticle、MountCamera。按角色与左右手隔离，第一人称手部和世界路径去重。验证切槽、换视角、下车与世界卸载。区分回调测试与实际画面。
- 改共用源码后在三个版本目录分别运行 build。宿主执行 verifyJinLib 与已有模拟，再用受影响客户端和开发世界复核。报告版本、事件、对照结果和未验证项。

## 网易

- 先查 [四端差异](https://github.com/Wang-Xiao-Jin/jin-lib/blob/main/docs/platforms.md) 和网易库 examples/client.py、examples/server.py。锁文件分模块时分别核对。使用 tools/package.py 改写前缀，光照再核对完整资源包、材质、阶段及 ShaderSDK。
- 每个维度保证物理步只有一个驱动。区分 NEW 与 ADOPT。只在客户端提交光照，清理过期与卸载引用。点光、光束、射灯分别用 add、add_ray、add_spot。
- 网易 0.4.0 的 physics.BlastField 复用单次事件的墙面查询，按维度与权限过滤，apply 自行换算速度。moving_cast 同时输入两端轴角和位移，极薄物体须细分物理步。参考 docs/blast.md 和 examples/blast.py。
- 从网易库根运行 python -B -m unittest discover -s tests 和 python -B tools/test_package.py。核实挂载包与后端后再下画面结论。不要把 Java 的 JarJar 或每刻速度直接应用到网易。

默认只解决请求中的目标。对照平台功能时区分公共库、宿主玩法与底层引擎，不自动补齐差异。
