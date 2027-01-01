# COUI 组件库未自带消费侧混淆规则，整体保留其类与成员
-keep class io.github.suqi8.coui.kmp.** { *; }

# Kotlin 元数据与协程
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlinx.coroutines.** { *; }

# Compose 生成的状态/委托 Lambda（AndroidX 自带消费规则之外的兜底）
-keepclassmembers class androidx.compose.runtime.** { *; }
-keepclassmembers class androidx.compose.ui.** { *; }

# 旧 Java 核心逻辑通过反射/序列化调用的入口保留
-keep class com.tunelab.musictag.** { *; }

# QuickJS 插件引擎：native 绑定与反射入口都靠名字，不能被混淆
-keep class app.cash.quickjs.** { *; }

# 宿主 API 由插件脚本按名字调用，方法名必须保留
-keep interface com.tunelab.musictag.plugin.PluginHost { *; }
-keep class com.tunelab.musictag.plugin.PluginHostImpl { *; }

# quickjs.jar 里的注解只在编译期有用
-dontwarn androidx.annotation.**
