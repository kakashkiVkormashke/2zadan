package ru.tochchka.androidcourse.cosmicshooter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.view.View
import kotlin.random.Random

data class Player(var x: Float = 0f, var y: Float = 0f)
data class Enemy(val x: Float, var y: Float, val speed: Float)
data class Bullet(val x: Float, var y: Float)

class GameView(context: Context) : View(context), Runnable {
    private val player = Player()
    private val enemies = mutableListOf<Enemy>()
    private val bullets = mutableListOf<Bullet>()
    private val unit = resources.displayMetrics.density
    private val radius = 15 * unit
    private val bulletRadius = 4 * unit
    private val shipWidth = 19 * unit
    private val shipPath = Path()
    private val shipPaint = paint(Color.rgb(48, 132, 255))
    private val cockpitPaint = paint(Color.rgb(185, 225, 255))
    private val enemyPaint = paint(Color.rgb(255, 75, 75))
    private val bulletPaint = paint(Color.YELLOW)
    private val textPaint = paint(Color.WHITE).apply { textSize = 20 * unit }

    private val ui = Handler(Looper.getMainLooper())
    private var gameThread: Thread? = null
    private var previousFrame = 0L
    private var timeToSpawn = 0.8f
    private var score = 0
    private var gameOver = false
    private var steeringFinger = -1

    // Игровое поле и списки меняются только в основном потоке.
    private val frame = Runnable {
        val now = System.nanoTime()
        if (previousFrame != 0L && width > 0 && height > 0 && !gameOver) {
            val seconds = ((now - previousFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
            update(seconds)
            invalidate()
        }
        previousFrame = now
        if (gameOver) stopGame()
    }

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    @Synchronized
    fun startGame() {
        if (gameThread != null || gameOver) return
        previousFrame = 0L
        gameThread = Thread(this, "CosmicShooter").also { it.start() }
    }

    @Synchronized
    fun stopGame() {
        gameThread?.interrupt()
        gameThread = null
        ui.removeCallbacks(frame)
        steeringFinger = -1
    }

    override fun run() {
        val current = Thread.currentThread()
        while (true) {
            synchronized(this) {
                if (gameThread != current) return
                // Если интерфейс занят, не копим старые кадры в очереди.
                ui.removeCallbacks(frame)
                ui.post(frame)
            }
            try {
                Thread.sleep(16)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        player.x = w / 2f
        player.y = (h - 48 * unit).coerceAtLeast(h / 2f)
    }

    private fun update(seconds: Float) {
        timeToSpawn -= seconds
        if (timeToSpawn <= 0f) {
            spawnEnemy()
            timeToSpawn = 0.85f
        }
        for (enemy in enemies) enemy.y += enemy.speed * seconds
        for (bullet in bullets) bullet.y -= 460 * unit * seconds

        for (index in bullets.lastIndex downTo 0) {
            val bullet = bullets[index]
            val hit = enemies.indexOfFirst { enemy ->
                val dx = bullet.x - enemy.x
                val dy = bullet.y - enemy.y
                val distance = radius + bulletRadius
                dx * dx + dy * dy <= distance * distance
            }
            if (hit != -1) {
                enemies.removeAt(hit)
                bullets.removeAt(index)
                score++
                vibrate()
            } else if (bullet.y < -bulletRadius) {
                bullets.removeAt(index)
            }
        }

        if (enemies.any { it.y + radius >= height }) gameOver = true
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        for (enemy in enemies) canvas.drawCircle(enemy.x, enemy.y, radius, enemyPaint)
        for (bullet in bullets) canvas.drawCircle(bullet.x, bullet.y, bulletRadius, bulletPaint)

        shipPath.reset()
        shipPath.moveTo(player.x, player.y - 23 * unit)
        shipPath.lineTo(player.x - shipWidth, player.y + 16 * unit)
        shipPath.lineTo(player.x + shipWidth, player.y + 16 * unit)
        shipPath.close()
        canvas.drawPath(shipPath, shipPaint)
        canvas.drawCircle(player.x, player.y, 6 * unit, cockpitPaint)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 20 * unit
        canvas.drawText("Счёт: $score", 12 * unit, 38 * unit, textPaint)

        if (gameOver) {
            canvas.drawColor(0x99000000.toInt())
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = 32 * unit
            canvas.drawText("GAME OVER", width / 2f, height / 2f, textPaint)
            textPaint.textSize = 16 * unit
            canvas.drawText("Коснись экрана для новой игры", width / 2f, height / 2f + 32 * unit, textPaint)
        }
    }

    private fun spawnEnemy() {
        val x = radius + Random.nextFloat() * (width - 2 * radius).coerceAtLeast(0f)
        enemies.add(Enemy(x, -radius, Random.nextInt(95, 190) * unit))
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        } ?: return
        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            vibrator.vibrate(25)
        }
    }

    private fun shoot() {
        bullets.add(Bullet(player.x, player.y - 23 * unit))
    }

    private fun steer(x: Float) {
        player.x = if (width > 2 * shipWidth) {
            x.coerceIn(shipWidth, width - shipWidth)
        } else {
            width / 2f
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (gameOver) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                enemies.clear()
                bullets.clear()
                score = 0
                gameOver = false
                timeToSpawn = 0.8f
                player.x = width / 2f
                steeringFinger = event.getPointerId(0)
                startGame()
            }
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                steeringFinger = event.getPointerId(0)
                steer(event.x)
            }
            MotionEvent.ACTION_POINTER_DOWN -> shoot()
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(steeringFinger)
                if (index >= 0) steer(event.getX(index))
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == steeringFinger) {
                    val newIndex = if (event.actionIndex == 0) 1 else 0
                    steeringFinger = event.getPointerId(newIndex)
                    steer(event.getX(newIndex))
                }
            }
            MotionEvent.ACTION_UP -> {
                steeringFinger = -1
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> steeringFinger = -1
        }
        return true
    }
}
