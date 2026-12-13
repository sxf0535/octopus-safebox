# 保留 BouncyCastle 的 Argon2 实现（反射调用路径较多，不混淆最稳妥）
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# 加密相关的数据类字段名参与 JSON 序列化，保留
-keepclassmembers class com.zhangyuanquan.safebox.core.** { *; }
