package com.sourcvpn.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.sourcvpn.app.R
import com.sourcvpn.app.data.model.DiagnosticReport
import com.sourcvpn.app.data.model.DiagnosticStatus
import java.io.File
import java.io.FileOutputStream

/**
 * Generates a dynamic-height Persian RTL diagnostic + subscription snapshot PNG
 * (redacting sensitive UUIDs & raw IP addresses) ready to send directly to Telegram Support.
 */
object DiagnosticShareCardGenerator {

    fun generateShareableReportImage(context: Context, report: DiagnosticReport): Uri? {
        return try {
            val width = 1080
            val pad = 54f
            val contentWidth = (width - pad * 2).toInt()
            val cardInnerWidth = contentWidth - 64

            val regularFont = ResourcesCompat.getFont(context, R.font.vazirmatn_regular) ?: Typeface.DEFAULT
            val boldFont = ResourcesCompat.getFont(context, R.font.vazirmatn_bold) ?: Typeface.DEFAULT_BOLD

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00E5B0")
                textSize = 44f
                typeface = boldFont
            }
            val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 27f
                typeface = regularFont
            }
            val cardTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 31f
                typeface = boldFont
            }
            val cardBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1")
                textSize = 27f
                typeface = regularFont
            }
            val techPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 22f
                typeface = regularFont
            }

            // Pre-measure layouts so no Persian line is ever clipped
            val timestampFa = JalaliCalendar.formatDateTime(
                if (report.completedAtMillis > 0L) report.completedAtMillis else System.currentTimeMillis()
            )
            val headerLayout = makeRtlLayout("گزارش عیب‌یابی SourcVPN", titlePaint, contentWidth)
            val metaLayout = makeRtlLayout("تاریخ بررسی: $timestampFa  |  شبکه: ${report.networkTypeFa}", metaPaint, contentWidth)

            val subLines = buildList {
                add("اشتراک: ${report.subscriptionName}")
                add("سرور: ${report.serverName}")
                add("حجم: ${report.subscriptionQuotaSummary}")
                add("اعتبار: ${report.subscriptionExpirySummary}")
                if (report.exitLocationDisplayFa.isNotBlank()) {
                    add("موقعیت خروجی: ${report.exitLocationDisplayFa}")
                }
            }
            val subHeaderLayout = makeRtlLayout("اطلاعات اشتراک و سرور انتخاب‌شده", cardTitlePaint, cardInnerWidth)
            val subLineLayouts = subLines.map { makeRtlLayout(it, cardBodyPaint, cardInnerWidth) }
            val subCardHeight = 48f + subHeaderLayout.height + 14f + subLineLayouts.sumOf { it.height + 8 }.toFloat()

            data class MeasuredStep(
                val color: Int,
                val titleLayout: StaticLayout,
                val bodyLayout: StaticLayout,
                val techLayout: StaticLayout?,
                val cardHeight: Float
            )

            val measuredSteps = report.steps.map { step ->
                val color = when (step.status) {
                    DiagnosticStatus.PASSED -> Color.parseColor("#10B981")
                    DiagnosticStatus.WARNING -> Color.parseColor("#F59E0B")
                    DiagnosticStatus.FAILED -> Color.parseColor("#EF4444")
                    else -> Color.parseColor("#64748B")
                }
                val badgeText = when (step.status) {
                    DiagnosticStatus.PASSED -> "سالم ✓"
                    DiagnosticStatus.WARNING -> "هشدار !"
                    DiagnosticStatus.FAILED -> "خطا ✕"
                    else -> "..."
                }
                val tLayout = makeRtlLayout("${step.titleFa}   [$badgeText]", cardTitlePaint, cardInnerWidth)
                val bLayout = makeRtlLayout(step.summaryFa, cardBodyPaint, cardInnerWidth)
                val tcLayout = step.technicalDetail.takeIf { it.isNotBlank() }?.let {
                    makeRtlLayout(it, techPaint, cardInnerWidth)
                }
                val h = 44f + tLayout.height + 10f + bLayout.height + (tcLayout?.let { it.height + 8f } ?: 0f)
                MeasuredStep(color, tLayout, bLayout, tcLayout, h.coerceAtLeast(130f))
            }

            val verdictTitlePaint = TextPaint(titlePaint).apply { textSize = 31f }
            val verdictTitleLayout = makeRtlLayout("نتیجه نهایی: ${report.overallSummaryFa}", verdictTitlePaint, cardInnerWidth)
            val verdictBodyLayout = makeRtlLayout(report.recommendedActionFa, cardBodyPaint, cardInnerWidth)
            val verdictHeight = 52f + verdictTitleLayout.height + 12f + verdictBodyLayout.height

            val totalHeight = (64f + headerLayout.height + 12f + metaLayout.height + 32f +
                subCardHeight + 28f +
                measuredSteps.sumOf { (it.cardHeight + 18f).toDouble() }.toFloat() +
                10f + verdictHeight + 86f).toInt().coerceAtLeast(1200)

            val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), totalHeight.toFloat(),
                    intArrayOf(Color.parseColor("#080E1C"), Color.parseColor("#0F1A30"), Color.parseColor("#091526")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), totalHeight.toFloat(), bgPaint)

            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#131F36") }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = Color.parseColor("#243554")
            }

            var y = 64f
            drawLayout(canvas, headerLayout, pad, y)
            y += headerLayout.height + 12f
            drawLayout(canvas, metaLayout, pad, y)
            y += metaLayout.height + 32f

            // Subscription Snapshot Card
            val subRect = RectF(pad, y, width - pad, y + subCardHeight)
            canvas.drawRoundRect(subRect, 28f, 28f, cardPaint)
            canvas.drawRoundRect(subRect, 28f, 28f, borderPaint)
            var innerY = y + 24f
            drawLayout(canvas, subHeaderLayout, pad + 30f, innerY)
            innerY += subHeaderLayout.height + 14f
            subLineLayouts.forEach { layout ->
                drawLayout(canvas, layout, pad + 30f, innerY)
                innerY += layout.height + 8f
            }
            y += subCardHeight + 28f

            // Diagnostic Step Cards
            for (ms in measuredSteps) {
                val stepRect = RectF(pad, y, width - pad, y + ms.cardHeight)
                canvas.drawRoundRect(stepRect, 24f, 24f, cardPaint)
                val stripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ms.color }
                canvas.drawRoundRect(
                    RectF(width - pad - 12f, y + 18f, width - pad, y + ms.cardHeight - 18f),
                    6f, 6f, stripPaint
                )
                var sy = y + 22f
                drawLayout(canvas, ms.titleLayout, pad + 26f, sy)
                sy += ms.titleLayout.height + 10f
                drawLayout(canvas, ms.bodyLayout, pad + 26f, sy)
                ms.techLayout?.let {
                    sy += ms.bodyLayout.height + 8f
                    drawLayout(canvas, it, pad + 26f, sy)
                }
                y += ms.cardHeight + 18f
            }

            // Verdict Banner
            y += 10f
            val verdictRect = RectF(pad, y, width - pad, y + verdictHeight)
            canvas.drawRoundRect(verdictRect, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#112A36")
            })
            canvas.drawRoundRect(verdictRect, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = Color.parseColor("#00E5B0")
            })
            var vy = y + 26f
            drawLayout(canvas, verdictTitleLayout, pad + 30f, vy)
            vy += verdictTitleLayout.height + 12f
            drawLayout(canvas, verdictBodyLayout, pad + 30f, vy)

            // Footer
            val footerLayout = makeRtlLayout(
                "تولیدشده توسط اپلیکیشن SourcVPN · اطلاعات محرمانه کانفیگ مخفی شده است",
                techPaint,
                contentWidth
            )
            drawLayout(canvas, footerLayout, pad, totalHeight - 54f)

            val dir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
            val outFile = File(dir, "sourcvpn_diagnostic_report.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            bitmap.recycle()

            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        } catch (_: Exception) {
            null
        }
    }

    private fun makeRtlLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
        val rtlText = "\u200F$text"
        return StaticLayout.Builder.obtain(rtlText, 0, rtlText.length, paint, width.coerceAtLeast(100))
            .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
            .setLineSpacing(6f, 1.0f)
            .setIncludePad(false)
            .build()
    }

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, left: Float, top: Float) {
        canvas.save()
        canvas.translate(left, top)
        layout.draw(canvas)
        canvas.restore()
    }
}
