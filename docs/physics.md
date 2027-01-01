# 物理内核

包名为 `io.github.wangxiaojin.jinlib.physics`。世界距离使用格。位移用本步的格数，角度、四元数和时间比例不要混用。服务端负责最终位置、受力和存档。客户端可读取姿态、绘制调试盒或预测放置结果。

## 一次碰撞的调用顺序

1. 用 `OrientedBox.fromAabb` 构造轴对齐盒，或传入中心、半尺寸和三条正交单位轴。保留前后两帧的盒，旋转时保持半尺寸不变。
2. 用 `bounds()` 做宽阶段筛选。空心容器通过 `withParts` 传底板和四壁，外包围盒只负责筛选。用 `intersects` 区分真实接触和空腔。
3. 用 `firstImpact(target, travel)` 获取最早命中的时间与法线。仅需时间用 `sweep`，双体旋转用四盒重载。先按相对运动计算，再将结果应用到各自的世界位移。无命中时检查返回值，移动比例至多取 1。
4. 初始重叠用 `minimumTranslationVector`，注意可能返回 null。以指向第一个盒子的单位法线传给 `ContactManifold.points`。批处理中用 `collect` 并提供两个不同的可复用列表。
5. `BodyMass` 由形状和 `PhysicsMaterial` 生成质量中心、逆质量与逆惯量。用 `inverseEffectiveMass` 算指定力臂和方向的响应，用 `angularResponse` 计算力矩响应。[示例](../examples/java/demo/Crate.java) 实现扫掠比例与偏心施力。

```java
OrientedBox body = OrientedBox.fromAabb(new AABB(0, 0, 0, 1, 1, 1));
OrientedBox wall = OrientedBox.fromAabb(new AABB(2, 0, 0, 3, 1, 1));
double time = body.sweep(wall, new Vec3(4, 0, 0));
```

这个例子中间隔 1 格，本步向右 4 格，首次接触比例约为 0.25。零位移和初始重叠要单独处理。高速旋转采用分步采样，不能把它当作任意角速度下的连续解析解。

## 其他接口与边界

| 入口 | 使用场景 |
| --- | --- |
| `PhysicsMaterial` | 密度须为正且有限，静摩擦不小于动摩擦，恢复系数和自旋保留率在 0 到 1 之间 |
| `IPhysicsBody`、`ISegmentedBody` | 宿主实现刚体与分节接触接口。抛出速度以格每游戏刻计，设置自旋用度每游戏刻 |
| `BlastField` | 一次爆炸构造一次，在多个受力目标之间复用环境采样。宿主判断伤害、权限和可受力对象 |
| `PhysicsPose`、`PropPoseUtil` | 规范化旋转、检查自旋、选择稳定姿态。对可能原地修改的四元数先复制 |
| `PropRestState` | 持续比较位置、姿态、锚点和支撑。缓存前检查区块与动态形状，支撑改变时唤醒 |
| `StringContacts`、`PropContacts` | 绳段邻接过滤、截面分离、支撑比例和接触速度 |

1.1.0 支持可选的 [World 固定物理步与求解器](world.md)。世界 tick、绳索拓扑、实体注册、玩家移动校验和网络同步仍由宿主负责。宿主不要重复施加位移或爆炸冲量。回归用例见 [LibraryChecks](../src/test/java/io/github/wangxiaojin/jinlib/lighting/LibraryChecks.java)。
