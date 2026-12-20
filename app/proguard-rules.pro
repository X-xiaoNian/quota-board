# quota-board release 混淆规则
# 项目未使用反射 / 序列化框架；WorkManager、androidx.core 自带 consumer 规则。
# 后续接入需要反射的库时，在此追加 keep。

# 崩溃堆栈可读性
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
