package com.yaz.launcher.ui.component

// The mark at rest is the icon: Modules/icons/README.md, "The loading mark's resting frame must equal the icon pixel for pixel". The mark is
// composed with running = false, the icon is ic_launcher_foreground drawn by the framework (a layer-list, which Compose's painterResource does
// not read) at the size the disc takes in the mark, and the pixels inside the disc's circle are compared, 3 per channel apart at most (rounding).
// Since 2026-12-23 the mark's tint is the theme's primary: the test gives the theme the icon's own tint as primary, so it proves the mark's layers
// equal the icon's once given the same tint.
// Compose's testing API (https://developer.android.com/develop/ui/compose/testing), captureToImage.
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.content.res.ResourcesCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.launcher.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class LoadingMarkRestTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theMarkAtRestIsTheIcon() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        // The infinite clock never lets the test idle: the clock is held, the first frame is the rest frame.
        compose.mainClock.autoAdvance = false
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.ic_launcher_disc))) {
                    Box(Modifier.size(200.dp).testTag("mark")) { LoadingMark(size = 200.dp, running = false) }
                }
            }
        }
        val mark = compose.onNodeWithTag("mark").captureToImage().asAndroidBitmap()
        val side = mark.width

        // The icon, its layers 108 dp whose disc is 294 of 432: drawn so the disc is DISC (0.70) of the mark, centred.
        val drawn = (side * 0.70f * 432f / 294f).toInt()
        val icon = ResourcesCompat.getDrawable(compose.activity.resources, R.drawable.ic_launcher_foreground, compose.activity.theme)!!
        val reference = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val from = (side - drawn) / 2
        icon.setBounds(from, from, from + drawn, from + drawn)
        icon.draw(Canvas(reference))

        val centre = side / 2f
        val radius = side * 0.70f / 2f * 0.85f
        var compared = 0
        var worst = 0
        for (y in 0 until side) for (x in 0 until side) {
            val dx = x + 0.5f - centre
            val dy = y + 0.5f - centre
            if (dx * dx + dy * dy > radius * radius) continue
            val a = mark.getPixel(x, y)
            val b = reference.getPixel(x, y)
            for (shift in intArrayOf(24, 16, 8, 0)) {
                worst = maxOf(worst, abs(((a shr shift) and 0xFF) - ((b shr shift) and 0xFF)))
            }
            compared++
        }
        assertTrue("pixels compared: $compared", compared > 1000)
        assertTrue("the mark at rest differs from the icon by $worst", worst <= 3)
    }
}
