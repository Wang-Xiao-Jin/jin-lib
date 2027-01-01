# 服务端物理世界

适用于 Java 1.1.0。参考可编译的 [Playground](../examples/java/demo/Playground.java) 和 [WorldChecks](../src/test/java/io/github/wangxiaojin/jinlib/physics/WorldChecks.java)。包路径为 `io.github.wangxiaojin.jinlib.physics`。

## 选择驱动方式

宿主已有物理步时，可以只调用 Shape、Collision、BlastField 和原有 OBB 工具。独立模拟用 World。为每个维度创建实例，加载时挂接刚体，卸载时按 ID 移除。只在服务端同一线程推进一次，把结果同步给客户端。请勿同时对同一实体执行原版移动和库内积分。

```java
World simulation = new World(new Vec3(0, -20, 0));
simulation.attach("floor", Shape.box(10, 1, 10), new Vec3(0, -.5, 0), 0, 1);
RigidBody marble = simulation.attach("marble", Shape.sphere(.2), new Vec3(0, 4, 0), 1, 2);
marble.impulse(new Vec3(1, 0, 0), marble.position());
simulation.advance(.05);
Vec3 center = marble.position();
```

| 量 | 契约 |
| --- | --- |
| 时间 | advance 接收秒。默认 0.01 秒固定步，每步 6 轮约束。最多追赶 32 步，保留余量。返回实际执行步数 |
| 坐标 | 挂接位置为局部原点的世界坐标。默认盒居中，尺寸为全长。网易 Shape 采用脚底坐标，接入时换算 |
| 运动 | 线速度为格每秒，角速度是世界坐标系弧度每秒。原有 BlastField 返回每刻增量，20 TPS 下线速度乘 20，自旋先转弧度再乘 20 |
| 质量 | 0 表示静态。正质量默认按外接球估算转动惯量，可用 inertia 指定局部对角值。叠加力只在下一固定步生效，持续力在 hooks 的前置回调中提交 |
| 碰撞 | 每个刚体固定一个层位，filters 接收碰撞掩码和查询掩码。双向允许才检测。pair 支持 SOLID、IGNORE、TRIGGER、FIRST_ONLY、SECOND_ONLY。单侧响应按注册参数的顺序解释 |
| 生命周期 | hooks 在每个子步前后调用。onContact 在求解后报告 BEGIN、STAY、END。显式 remove 会丢弃关联关节和接触记录。回调中不要递归 advance |

## 查询和放置

- `Shape.sphere(r)` 和 `Shape.capsule(r, length)` 使用球形边界，length 为 Y 轴上两球心间距。convex 接受 4 到 64 个不同的非共面顶点。建模时预先生成，避免每帧重建。transformed 后用 compound 组合，内部空隙可通过射线。
- `Collision.closest` 给出投影间隔、近似接触点和第二个形状指向第一个形状的法线。正间隔表示分离，间隔并非任意凸体之间的精确欧氏距离。sweep 使用两条 Motion，位移和世界轴转角均为本次查询总量。返回比例在 0 到 1 之间。极薄、擦边、高速多次碰撞需进一步细分步长。
- `raycast` 按查询掩码选最近命中。fitFace 沿法线移动到支撑面并检查其他形状，返回空表示阻塞。宿主负责提供有效面、判断区块加载与权限，放置前在服务端重查。库不会主动扫描 Minecraft 世界。用方块实际碰撞形状生成质量为零的地形，跟随区块和方块更新移除旧形状。

## 关节和软体

`connect` 使用两个世界锚点，将两端转换为局部坐标。attachToBlock 的第二端为固定世界锚，方块消失时由宿主 detach。

| 模式 | 约束 |
| --- | --- |
| FIXED | 限制平移并保持初始相对旋转 |
| BALL | 两锚点重合，旋转自由 |
| HINGE | 绕指定轴转动，limits 用弧度，motor 接收弧度每秒和最大力矩 |
| SLIDER | 沿指定轴滑动，limits 用格 |
| ROPE | 超过 length 后拉紧 |
| SPRING | 沿两锚点连线施加弹力和阻尼，spring 指定刚度和阻尼 |

enabled 暂停约束。breaking 设置单次求解的力与力矩阈值，broken 后世界移除关节。SoftBody 使用 XPBD 距离约束，可通过 edge 连边、pin 固定端点、impulse 施加速度变化。configure 设置柔度、阻尼、断裂伸长比和碰撞层。网格节点对刚体做单向位置修正，未实现软体自碰撞或双向反作用。

## 适用范围

当前求解器适合小规模道具和示例场景，刚体对检测会枚举所有组合。高速平移和旋转采用有次数上限的保守推进，首次接触后停止本步剩余运动。没有 PhysX 原生绑定、多点持续接触缓存、自动休眠或自动分区。大规模场景要按活跃区域分组，复杂堆叠先在目标世界验证。
