# 场景深度补光

`io.github.wangxiaojin.jinlib.lighting` 分为光源队列 `DynamicLights` 和 OpenGL 合成器 `DepthPass`。调用只发生在客户端。光照不写入方块光引擎，不生成发光方块，也不能用于怪物生成、植物生长、服务端亮度判定。

## 1. 定义光源

```java
DynamicLights scene = new DynamicLights();
DynamicLights.Profile warm = new DynamicLights.Profile(4, .75, .08, .25, 0xffb750, true);
scene.add("torch", warm, position, seconds);
scene.ray("beam", warm, start, end, .12, .4, seconds);
scene.spot("lamp", warm, position, direction, 6, 42, .4, seconds);
```

| 参数 | 含义 | 注意事项 |
| --- | --- | --- |
| radius | 点光半径，单位格 | 正有限值，范围外表面补光为零 |
| level、volume | 表面强度、体积散射，均为 0 到 1 | volume 为 0 时仍有表面响应 |
| duration、color、flicker | 寿命秒数、RGB、是否闪烁 | 使用游戏时钟，暂停时冻结 |
| owner | 宿主内唯一且稳定的对象或标识 | 复用时更新同一个光源，传 null 创建独立脉冲 |
| width、angle、softness | 光束直径、射灯完整锥角、边缘柔化 | 方向非零，角度在 0 和 180 度之间，柔化取 0 到 1 |

保持同一光源 ID，避免把每帧位置用作 ID。持续光在寿命的前 65% 保持，独立脉冲为 25%，之后平滑淡出。调用 `stop(owner)` 立即移除，`expire(seconds)` 清理过期项。队列至多保留 128 项，每帧按强度、范围与距离选择最多 16 项，重叠项会压低增益。设置 `budget(0)` 会清空队列。

## 2. 提交至场景

每个宿主持有一个 [Lamp](../examples/java/demo/Lamp.java) 或等价对象。入参 `Target(color, depth, width, height, matrix, zeroToOne)` 要来自同一帧、同一尺寸的单采样 GL_TEXTURE_2D。矩阵为投影乘以只含旋转的视图，顶点位置相对相机。时间建议用 `(level.getGameTime() + (double) partialTick) / 20.0`。

| 版本 | RenderLevelStageEvent 接入位置 | 纹理和矩阵 |
| --- | --- | --- |
| Forge 1.20.1 | AFTER_PARTICLES | 主目标 getColorTextureId / getDepthTextureId，投影乘 getPoseStack().last().pose()，zeroToOne 为 false |
| NeoForge 1.21.1 | AFTER_PARTICLES | 同上两张纹理，投影乘 getModelViewMatrix()，zeroToOne 为 false |
| NeoForge 26.1.2 | AfterTranslucentFeatures | 先确认主目标颜色和深度都是 GlTexture，取 glId()。cameraRenderState.projectionMatrix 乘 viewRotationMatrix，读取 RenderSystem.getDevice().isZZeroToOne() |

```java
Matrix4f matrix = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
DepthPass.Target target = new DepthPass.Target(sceneTarget.getColorTextureId(),
        sceneTarget.getDepthTextureId(), sceneTarget.width, sceneTarget.height, matrix, false);
pass.render(scene, target, event.getCamera().getPosition(), seconds, point -> 1.0);
```

上段对应 1.21.1。最后一个参数是环境系数函数，可在白天露天位置返回 0.4，在室内和夜晚返回 1。合成器从深度还原表面位置，用屏幕导数估算法线，按距离、朝向、表面颜色和视线内散射合成。通过临时颜色目标回写，保留原深度。退出世界时调用 `scene.clear()`，GL 上下文仍然有效时在渲染线程调用 `pass.close()`。

## 3. 验收和限制

固定视角和灰色台阶，对照无光、暖光、到期、冷光四帧，同时读取同一方块的 BLOCK 亮度。应观察到表面颜色改变、到期还原和方块光不变。再测试重叠、暂停、换世界与窗口尺寸改变。若完全无光，先查预算、时间单位、场景矩阵、深度约定，再查 JAR 中的 depth.frag。若光随视角漂移，检查是否重复减去了相机位置。

屏幕深度只描述摄像机能看见的表面。这种方法没有从每个灯位重绘阴影图，无法保证墙后投影或屏幕外遮挡。半透明物体、手部、HUD、外部光影包和非 OpenGL 后端需要分别验证。停用时跳过合成，不回退到动态方块光。

## 1.1.0 日照、像素网格和外部写入

- 每个世界创建一个 `Daylight`，提供列顶高度回调。未知列返回 OptionalInt.empty()，不要强制加载区块。每帧把 `sky.update(seconds, dayTicks, overworld)` 的结果传给 DepthPass.render 的 exposure。缓存周期 0.25 秒，换世界调用 reset。正午露天增益为 0.4，遮蔽和夜间为 1。已有宿主曝光时只能选一种。
- `lights.pixelGrid(new PixelGrid(16, false, true, false))` 表示每格 16 像素、世界对齐、硬边。分辨率为 2 到 128 的二次幂。第二项为 true 时按每盏灯的跨度分配像素，第三项为 false 时随灯移动，最后一项控制平滑。传 null 关闭。点光、光束和射灯分别使用直径、长度和锥底直径。体积散射与网格相位共享参数，开启网格会量化散射值。
- `submitFrame` 供自定义着色器适配器使用，单帧最多 16 项，每项连续三个 vec4。写入器须按 count 读取，空帧必须清除旧槽。参考 [HandLamp](../examples/java/demo/HandLamp.java) 和内置 depth.frag。默认 OpenGL 路径仍由 DepthPass 绘制。同一帧只合成一次。网易 ShaderSDK 和 RenderDragon 的槽位映射仍由对应平台实现。
