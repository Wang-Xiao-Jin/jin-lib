# 四端能力与使用边界

Java 1.1.0 共用实现，分别编译 Forge 1.20.1、NeoForge 1.21.1、NeoForge 26.1.2。网易对照 [jin-netease-lib](https://github.com/Wang-Xiao-Jin/jin-netease-lib) 0.4.0。宿主可能按模块锁定不同修订，升级前检查实际依赖。

| 能力 | Java 三版 | 网易 ModSDK |
| --- | --- | --- |
| 点光、光束、射灯、体积散射 | DynamicLights、DepthPass | Lighting、depth_light |
| 日照和像素网格 | Daylight、PixelGrid，按场景启用 | Daylight、PixelGrid |
| 后处理 | OpenGL 场景合成，可导出 FrameWriter 数据 | 按阶段或后端槽位写入，ShaderSDK 与 RenderDragon 取决于实际写入接口 |
| 盒、复合体、球、胶囊、凸包 | 局部原点与全尺寸，Shape 和 Collision | 脚底坐标，Shape、Sphere、Capsule、Convex |
| 两个物体同时移动旋转 | Collision.sweep 与 OrientedBox.sweep | moving_cast，结合平移与有限角度采样 |
| 爆炸场 | BlastField，复用世界坚固面查询 | BlastField，传入坚固面回调，可通过 apply 接入 PhysX 刚体 |
| 世界步和过滤 | World.advance，自有固定步，双向、单侧、触发、忽略 | World 与 PhysX 前后步、层、过滤、事件 |
| 关节与软体 | 六类 Joint 和 XPBD 距离网格 | 原生关节与 SoftBody 距离网格 |
| 拾取与贴面 | raycast、fitFace，对挂接形状检查阻挡 | raycast、fit_face，结合引擎方块和姿态选择 |
| 手持与相机 | HeldItem、HeldPose、HeldParticle、MountCamera，通过宿主渲染和相机事件调用 | held_item、held_pose、held_particle、mount_camera，资源和客户端接口配合 |
| 分发 | JarJar，Forge 使用重映射发行包 | Python 命名空间与资源包合并 |

## 迁移时先检查

Java 的独立求解器与网易 PhysX 采用不同的接触、约束和碰撞检测算法。相同输入不能保证逐帧一致。Java 的 FrameWriter 输出光源数据，宿主需对接实际后端。两端相机坐标、骨骼定位和渲染提交阶段都要适配。Java 参考 [世界](world.md)、[场景光照](lighting.md)、[手持和相机](held.md)。网易参考库内 docs/blast.md 和 examples/blast.py。

## 网易最小用法

在网易库根运行 `python -B tools/package.py runtime.zip --namespace my_scripts`。脚本目录与导入前缀须匹配。光照另用 `python -B tools/light_resources.py --base <完整资源包目录> light.zip` 合并资源，核对主材质、阶段、实际后端和 ShaderSDK。不要直接覆盖其他模组的后处理注册。

```python
from my_scripts.jin_netease_lib import physics as px

world = px.World.from_server(server_api, gravity)
world.define('crate', px.Shape((0.6, 0.8, 0.6)))
body = world.attach(actor_id, dimension, 'crate', px.NEW)
body.apply_impulse_at_center((1.5, 2., 0.))
```

只对宿主新建、尚无 PxActor 的实体使用 NEW。已准备好的触发器使用 ADOPT。宿主分别在模拟前后调用 before(args) 和 after(args)，移除实体时调用 removed(actor_id)。重力取游戏实际配置，速度与 Java 的每刻单位不能直接互换。客户端参考 [点光示例](https://github.com/Wang-Xiao-Jin/jin-netease-lib/blob/main/examples/client.py) 的帧更新和退出清理。

两端都应单独测试实体卸载、光源过期、离开世界与多宿主共存。接口存在、离线测试通过、实际游戏画面属于不同的验证层级。
