# kotlinx.serialization 自带 consumer rules；保留模型类序列化元数据。
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.ccdc321.portdiff.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.ccdc321.portdiff.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
