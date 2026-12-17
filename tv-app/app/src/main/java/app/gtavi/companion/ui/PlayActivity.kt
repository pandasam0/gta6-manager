package app.gtavi.companion.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.gtavi.companion.data.Store
import app.gtavi.companion.play.GameLauncher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "افتح اللعبة" tile on the TV home: wakes the PS5, starts translation and switches the screen to the PS5. */
class PlayActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = Ui.column(this).apply { gravity = Gravity.CENTER }
        root.addView(Ui.text(this, "افتح اللعبة", 34f, true))
        val step = Ui.text(this, "جاري التجهيز...", 22f)
        root.addView(step)
        setContentView(root)
        if (Store(this).registration() == null) {
            startActivity(Intent(this, SetupActivity::class.java)); finish(); return
        }
        lifecycleScope.launch {
            val ok = GameLauncher.open(this@PlayActivity) { s -> runOnUiThread { step.text = s } }
            delay(if (ok) 800 else 6000)
            finish()
        }
    }
}
