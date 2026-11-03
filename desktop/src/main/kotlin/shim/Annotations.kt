package androidx.annotation

import kotlin.reflect.KClass

@Retention(AnnotationRetention.SOURCE)
annotation class OptIn(vararg val markerClass: KClass<out Annotation>)
