package cn.paperforge.lite

import androidx.appcompat.app.AppCompatActivity

/** 精简版占位实现：不引入任何 OCR 依赖，也不显示识别入口。 */
object OcrFeature {
    fun bindButton(activity: AppCompatActivity) = Unit
}
