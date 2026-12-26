package ca.cleantvlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.LruCache
import android.view.ViewGroup
import android.widget.ScrollView
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * ScrollView that stays strictly non-focusable (so D-pad focus never stalls on it)
 * and draws a subtle top-edge gradient fade once scrolled, modeled on CleanYourTV's TopFade.
 */
class TopFadeScrollView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    private val fadeBaseColor: Int = Color.rgb(16, 20, 28)
) : ScrollView(context, attrs) {

    constructor(context: Context, fadeBaseColor: Int) : this(context, null, fadeBaseColor)

    private val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cachedShaderHeight = -1f
    private var cachedFadeLengthPx = -1f
    private val maxFadePx = CleanTVTheme.dp(context, 28).toFloat()

    init {
        isFillViewport = true
        isFocusable = false
        isFocusableInTouchMode = false
        descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        isVerticalScrollBarEnabled = false
        clipChildren = false
        clipToPadding = false
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val fadeHeight = min(maxFadePx, scrollY.toFloat().coerceAtLeast(0f))
        if (fadeHeight <= 1f || width <= 0) return

        val topY = scrollY.toFloat()
        if (fadeHeight != cachedFadeLengthPx || topY != cachedShaderHeight) {
            val solid = (fadeBaseColor and 0x00FFFFFF) or (0xEB shl 24)
            val transparent = fadeBaseColor and 0x00FFFFFF
            fadePaint.shader = LinearGradient(
                0f, topY,
                0f, topY + fadeHeight,
                solid, transparent,
                Shader.TileMode.CLAMP
            )
            cachedFadeLengthPx = fadeHeight
            cachedShaderHeight = topY
        }
        canvas.drawRect(0f, topY, width.toFloat(), topY + fadeHeight, fadePaint)
    }
}

/**
 * Samples vibrant artwork colours and tiny 48x27 blurred backdrops (HeroArt pattern)
 * for dynamic ambient lighting and icon-tinted drawer cards without hurting TV memory.
 */
object CleanTVArtwork {
    private const val HERO_W = 48
    private const val HERO_H = 27
    private const val SATURATION = 1.6f

    private val colorCache = LruCache<String, Int>(64)
    private val heroCache = LruCache<String, Bitmap>(16)

    fun clearCaches() {
        colorCache.evictAll()
        heroCache.evictAll()
    }

    fun accentForApp(key: String, drawable: Drawable?, fallback: Int): Int {
        colorCache.get(key)?.let { return it }
        val sampled = sampleAccentColor(drawable, fallback)
        colorCache.put(key, sampled)
        return sampled
    }

    fun tintedIconCardDrawable(
        context: Context,
        key: String,
        drawable: Drawable?,
        radiusDp: Int,
        accentFallback: Int
    ): Drawable {
        val accent = accentForApp(key, drawable, accentFallback)
        val (topColor, bottomColor) = ArtworkColorSampler.darkCardGradientFromAccent(accent)
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(topColor, bottomColor)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = CleanTVTheme.dp(context, radiusDp).toFloat()
            setStroke(
                CleanTVTheme.dp(context, 1),
                ArtworkColorSampler.withAlpha(accent, 115)
            )
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(30, 255, 255, 255), Color.TRANSPARENT)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = CleanTVTheme.dp(context, radiusDp).toFloat()
        }
        return LayerDrawable(arrayOf(base, sheen)).apply {
            setLayerInset(1, 0, 0, 0, CleanTVTheme.dp(context, 24))
        }
    }

    fun heroBackdropBitmap(key: String, drawable: Drawable?): Bitmap? {
        if (drawable == null) return null
        heroCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val built = buildBlurredHero(drawable) ?: return null
        heroCache.put(key, built)
        return built
    }

    private fun sampleAccentColor(drawable: Drawable?, fallback: Int): Int {
        if (drawable == null) return fallback
        return try {
            val bitmap = renderSmallCopy(drawable, 24, 24) ?: return fallback
            val pixels = IntArray(24 * 24)
            bitmap.getPixels(pixels, 0, 24, 0, 0, 24, 24)
            bitmap.recycle()
            ArtworkColorSampler.sampleAccentColor(pixels, fallback)
        } catch (_: Exception) {
            fallback
        }
    }

    private fun buildBlurredHero(drawable: Drawable): Bitmap? {
        return try {
            val big = renderSmallCopy(drawable, HERO_W * 4, HERO_H * 4, Color.BLACK) ?: return null
            val half = Bitmap.createScaledBitmap(big, HERO_W * 2, HERO_H * 2, true)
            big.recycle()
            val small = Bitmap.createScaledBitmap(half, HERO_W, HERO_H, true)
            half.recycle()

            var pixels = IntArray(HERO_W * HERO_H)
            small.getPixels(pixels, 0, HERO_W, 0, 0, HERO_W, HERO_H)
            saturate(pixels)
            repeat(3) {
                pixels = boxBlur(pixels, HERO_W, HERO_H, 2, horizontal = true)
                pixels = boxBlur(pixels, HERO_W, HERO_H, 2, horizontal = false)
            }
            val out = if (small.isMutable) small else small.copy(Bitmap.Config.ARGB_8888, true).also {
                small.recycle()
            }
            out.setPixels(pixels, 0, HERO_W, 0, 0, HERO_W, HERO_H)
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun renderSmallCopy(
        live: Drawable,
        w: Int,
        h: Int,
        fillBg: Int = Color.TRANSPARENT
    ): Bitmap? {
        val d = live.constantState?.newDrawable()?.mutate() ?: live
        val saved = Rect(d.bounds)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (fillBg != Color.TRANSPARENT) {
            canvas.drawColor(fillBg)
        }
        d.setBounds(0, 0, w, h)
        d.draw(canvas)
        d.bounds = saved
        return bitmap
    }

    private fun saturate(px: IntArray) {
        for (i in px.indices) {
            val p = px[i]
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            px[i] = Color.rgb(
                clampByte(lum + (r - lum) * SATURATION),
                clampByte(lum + (g - lum) * SATURATION),
                clampByte(lum + (b - lum) * SATURATION)
            )
        }
    }

    private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean): IntArray {
        val dst = IntArray(src.size)
        val span = radius * 2 + 1
        if (horizontal) {
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    var r = 0
                    var g = 0
                    var b = 0
                    for (k in -radius..radius) {
                        val c = src[row + (x + k).coerceIn(0, w - 1)]
                        r += Color.red(c)
                        g += Color.green(c)
                        b += Color.blue(c)
                    }
                    dst[row + x] = Color.rgb(r / span, g / span, b / span)
                }
            }
        } else {
            for (x in 0 until w) {
                for (y in 0 until h) {
                    var r = 0
                    var g = 0
                    var b = 0
                    for (k in -radius..radius) {
                        val c = src[(y + k).coerceIn(0, h - 1) * w + x]
                        r += Color.red(c)
                        g += Color.green(c)
                        b += Color.blue(c)
                    }
                    dst[y * w + x] = Color.rgb(r / span, g / span, b / span)
                }
            }
        }
        return dst
    }

    private fun clampByte(v: Float): Int = v.roundToInt().coerceIn(0, 255)
}
