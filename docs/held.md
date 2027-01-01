# 手持、粒子与骑乘相机

Java 入口位于 `io.github.wangxiaojin.jinlib.client`。示例见 [HandLamp.java](../examples/java/demo/HandLamp.java)，生命周期回归见 [ClientChecks.java](../src/test/java/io/github/wangxiaojin/jinlib/client/ClientChecks.java)。

## 手持模型

1. 每位可见角色、每只手各用一个 HeldItem。用物品标识和 FIRST_PERSON 或 THIRD_PERSON 注册模型回调。宿主传入原生动画后的矩阵，模型点采用每格 16 单位。
2. HeldPose 的 wrist 表示目标腕点，grip 表示模型握点。按偏航、俯仰、翻滚顺序应用角度。左手镜像腕点 X、偏航和翻滚。模型自带镜像时先核对手性。
3. draw 返回 true 时已提交绑定模型，宿主按需取消该物品的默认绘制。未绑定则保留原版。切槽、隐藏手或卸载世界时调用 close。不要在物品栏 GUI 中调用手部绘制入口。

## 粒子和光源

Emitter.draw 收到变换后的定位点。第一人称回调仅在物品和手臂渲染批次提交，第三人称在对应实体渲染批次提交。帧序号传真实渲染帧，同视角重复提交同一帧会跳过第二次粒子调用。跨视角或隐藏时清理旧发射器。宿主仍需排除本地玩家在同一帧的另一条世界粒子路径。

HeldParticle.project 接收朝 -Z 的手部视图坐标、手部与世界垂直视野角、目标深度和相机到世界矩阵，用于发射瞬间衔接世界轨迹。转换得到的世界点可传入 DynamicLights。持续手持粒子应留在手部路径。

## 骑乘相机

为本地骑手实现 MountCamera.Adapter。capture 保存原状态，apply 把位移与角度交给当前相机事件，restore 负责恢复。每帧输入原始相机位置和玩家角度，避免偏移累积。front 仅用于前置第三人称。开启 inversion 时会在接近垂直方向时翻转并输出滚转角。下车、断开或换世界时 close。碰撞、视角输入和具体事件注册归宿主。

网易侧分别使用 held_item、held_pose、held_particle、mount_camera。附加模型、骨骼定位点和 Molang 条件由资源包管理，不能直接复用 Java 矩阵。Java 示例展示公共回调契约，实际物品、模型、相机事件与资源需由宿主绑定。
