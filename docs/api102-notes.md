# OmniClone 升级 libxposed API 102 适配笔记

## 1. 核对依据（官方产物与源码）

本次适配均基于 Maven Central 官方发布的 `io.github.libxposed:api:102.0.0` 真实产物与源码（非凭记忆编写）：

- **Maven Central 元数据**：`https://repo1.maven.org/maven2/io/github/libxposed/api/maven-metadata.xml`
  - 已发布版本：`101.0.0`、`101.0.1`、`102.0.0`（注意官方版本号为 `102.0.0`，打包类型为 `aar`，无传递依赖）。
- **本地仓库落盘**：已将官方 `api-102.0.0.aar`、`api-102.0.0.pom`、`api-102.0.0.module` 存入 `repo/io/github/libxposed/api/102.0.0/`；类文件字节码版本为 Java 17（major 61），与本项目 `JavaVersion.VERSION_17` 兼容。
- **源码核对**：从 `api-102.0.0-sources.jar` 逐一核对了 `XposedInterface.java`、`XposedInterfaceWrapper.java`、`XposedModule.java`、`XposedModuleInterface.java`，并参考官方 `libxposed/example`（`ModuleMainKt.kt`、`module.prop`、`app/build.gradle.kts`）。

---

## 2. API 100 → API 102 真实破坏性变化对照

| 项目 | API 100（旧版） | API 102（102.0.0 实测源码） |
| --- | --- | --- |
| Maven 坐标 | `io.github.libxposed:api:100`（本地 jar） | `io.github.libxposed:api:102.0.0`（官方 Maven Central AAR） |
| `module.prop` | `minApiVersion=100` / `targetApiVersion=100` | `minApiVersion=102` / `targetApiVersion=102` |
| 入口类构造器 | `class OmniCloneModule(base: XposedInterface, param: ModuleLoadedParam) : XposedModule(base, param)` | 必须为无参公开构造器：`class OmniCloneModule : XposedModule()`；框架随后调用 `attachFramework(...)` 与 `onModuleLoaded(param)` |
| API 版本常量/查询 | `XposedInterface.API` | 移除 `API`；改用静态常量 `XposedInterface.LIB_API`（= `API_102` = 102）与运行时方法 `getApiVersion()`（Kotlin 属性 `apiVersion`） |
| 包加载回调 | `onPackageLoaded(PackageLoadedParam)`，通过 `param.classLoader` 取类加载器 | 拆分为两阶段：`onPackageLoaded(PackageLoadedParam)`（仅 `defaultClassLoader`，`@RequiresApi(Q)`）和 `onPackageReady(PackageReadyParam)`（`AppComponentFactory` 就绪后提供最终 `param.classLoader`）。Hook 安装迁移至 `onPackageReady` |
| `system_server` 回调 | `onSystemServerLoaded(SystemServerLoadedParam)` | 重命名为 `onSystemServerStarting(SystemServerStartingParam)`（本项目保持空实现，不 Hook `system_server`） |
| Hook 注册方式 | `module.hook(method, HookerClass::class.java)` + `@XposedHooker` + `@BeforeInvocation` / `@AfterInvocation` + `BeforeHookCallback` / `AfterHookCallback` | 全部注解与前后回调接口均已移除；改为链式构建器 `module.hook(executable).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain -> ... }` |
| 拦截模型（`Hooker` & `Chain`） | `callback.returnAndSkip(val)` / `callback.result = val` / `callback.args` / `callback.thisObject` | OkHttp 风格拦截器 `Hooker.intercept(chain: Chain)`：通过 `chain.thisObject`、`chain.args` / `chain.getArg(i)` 读取入参，直接 `return value` 短路原方法，或调用 `chain.proceed()` 执行后续链与原方法并处理返回值 |
| `aar-metadata.properties` 备注 | 无 | `api-102.0.0.aar` 内含 `minCompileSdk=37`，但以 `compileOnly` 引入时不进入运行时 AAR 合并链路（本地构建将实测验证 AGP 8.2.2 + compileSdk 34 是否通过） |

---

## 3. 改动清单

1. **本地 Maven 仓库与构建配置**
   - 新增 `repo/io/github/libxposed/api/102.0.0/`（`api-102.0.0.aar`、`api-102.0.0.pom`、`api-102.0.0.module`）。
   - 修改 `app/build.gradle.kts`：依赖改为 `compileOnly("io.github.libxposed:api:102.0.0")`，版本升至 `versionCode = 2`、`versionName = "1.1.0"`。
2. **Xposed 模块元信息**
   - 修改 `app/src/main/resources/META-INF/xposed/module.prop`：`minApiVersion=102`、`targetApiVersion=102`，保持 `staticScope=false`。
   - 保持 `java_init.list`（`io.github.x0wlx.omniclone.OmniCloneModule`）和 `scope.list`（三包 `com.bbk.launcher2`、`com.vivo.doubleinstance`、`com.vivo.sps`）不变。
3. **入口与 Hook 代码适配（保持原有全部 Hook 点、过滤逻辑、try-catch 兜底与 `OmniClone` 日志 tag 不变）**
   - `OmniCloneModule.kt`：改为无参构造器 `class OmniCloneModule : XposedModule()`；在 `onModuleLoaded(param)` 中记录 `processName`、`isSystemServer`、运行时 `apiVersion`；将三包分发迁移至 `onPackageReady(param: PackageReadyParam)`；将 `onSystemServerLoaded` 更新为空实现的 `onSystemServerStarting`。
   - `LauncherHooks.kt`：将 `b0.c.N(com.bbk.launcher2.data.info.i)` 适配为 `module.hook(targetMethod).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain -> ... }`；前置判断置于 `try-catch` 内，命中第三方非系统应用则直接返回 `true`，异常或未命中则回落 `chain.proceed()`。
   - `DoubleInstanceHooks.kt`：
     - `com.vivo.doubleinstance.c.N(int, String)`：适配为 `intercept { chain -> ... }`，前置判断在 `try-catch` 内，命中则直接返回 `true`，否则 `chain.proceed()`。
     - `com.vivo.doubleinstance.ConfigHelper.y(String)`：同上。
     - `com.vivo.doubleinstance.ConfigHelper.t()`：先调用 `val original = chain.proceed()`，再在 `try-catch` 内合并第三方包名列表，异常时直接返回 `original`。
4. **模块自适应图标（Adaptive Icon）与 Manifest**
   - 新增矢量前景 `app/src/main/res/drawable/ic_launcher_foreground.xml`（双重叠圆角方块 + 镜像分身层次，贴合应用分身/双开主题）。
   - 新增矢量背景 `app/src/main/res/drawable/ic_launcher_background.xml`（深邃蓝紫渐变底色）。
   - 新增 `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml`（本项目 `minSdk = 30`，Android 11+ 原生支持 adaptive-icon）。
   - 修改 `app/src/main/AndroidManifest.xml`：在 `<application>` 上挂载 `android:icon="@mipmap/ic_launcher"` 和 `android:roundIcon="@mipmap/ic_launcher_round"`。
5. **本地构建验证**
   - 使用 `./gradlew --no-daemon -Xmx512m`（配合本地 JDK 17）执行构建并验证 APK 产物的 `META-INF/xposed/*`、Manifest、图标资源与版本信息。
