# 四端能力与使用边界

Java 三个目录在同一版本号下维护。网易使用 [jin-netease-lib](https://github.com/Wang-Xiao-Jin/jin-netease-lib) 的 Python 源码，以下对照基于源码快照 64cb6bd。宿主锁文件可能为光照、物理、手持和相机分别指定修订，不能仅按包版本判断。

| 功能 | Java 1.20.1 / 1.21.1 / 26.1.2 | 网易 ModSDK |
| --- | --- | --- |
| 场景光 | DynamicLights 与 DepthPass，彩色点光、光束、射灯、曝光回调、重叠限亮 | Lighting 与 depth_light，另有 Daylight、PixelGrid 及 ShaderSDK 后端 |
| 深度合成 | OpenGL 单次全屏绘制，最多 16 项 | 按平台写后处理阶段或后端槽位，须同步材质和着色器 |
| 几何与接触 | OBB、复合盒、旋转扫掠、接触区域、惯量 | 旋转盒、复合形状、球、胶囊、凸形等。各形状的查询和求解支持需逐项确认 |
| 求解与调度 | 计算内核与刚体接口。实体调度、绳索求解、网络和放置仍归宿主 | World 封装引擎物理步、层与过滤、关节、软体、射线和放置，依赖引擎支持 |
| 爆炸 | BlastField 复用爆心与墙面采样，宿主分配受力 | 可向刚体施加冲量，爆炸规则由宿主给出 |
| 手持与相机 | 本库没有注册手持渲染和骑乘相机 | held_item、held_pose、held_particle、mount_camera 可按需导入 |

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
