package com.stackapp.stack.offbalance

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A score card built solely from the saved poses. No account or device information. */
suspend fun shareTower(context: Context, frame: BalanceFrame, skin: BalanceSkin,
                       mode: Difficulty, score: Int, trial: Int) {
    val uri = withContext(Dispatchers.Default) {
        val bitmap = Bitmap.createBitmap(900,1200,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val palette = skin.palette
        canvas.drawColor(palette.background.toArgb())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            color = palette.ink.toArgb()
            textAlign = Paint.Align.CENTER
            textSize = 38f
        }
        val name = if(trial<0) mode.title else "TRIAL 0${trial+1}"
        canvas.drawText("STACK   /   $name",450f,85f,paint)
        paint.textSize = 96f
        canvas.drawText("$score " + if(score==1)"layer" else "layers",450f,204f,paint)
        val view = SceneViewport.fit(frame, 820f, 820f)
        canvas.save()
        canvas.translate(40f + view.x,230f + view.y)
        canvas.scale(view.scale,-view.scale)
        val colors = listOf(palette.paper,palette.primary,palette.accent)
        for (piece in frame.pieces + frame.beam) {
            canvas.save()
            canvas.translate(piece.x,piece.y)
            canvas.rotate(Math.toDegrees(piece.angle.toDouble()).toFloat())
            val path = Path()
            pieceOutline(piece.kind,piece.width,piece.height).forEachIndexed { i,v ->
                if(i==0)path.moveTo(v.x,v.y) else path.lineTo(v.x,v.y)
            }
            path.close()
            paint.color = colors[piece.color].toArgb()
            canvas.drawPath(path,paint)
            canvas.restore()
        }
        paint.color = palette.ink.toArgb()
        canvas.drawPath(Path().apply {moveTo(0f,-.1f);lineTo(.56f,-.66f);lineTo(-.56f,-.66f);close()},paint)
        canvas.restore()
        paint.textSize = 42f
        canvas.drawText("Can you get ${score+1}?",450f,1120f,paint)
        val directory = File(context.cacheDir,"towers").apply { mkdirs() }
        directory.listFiles()?.filter { it.lastModified() < System.currentTimeMillis()-86_400_000L }
            ?.forEach { it.delete() }
        val file = File.createTempFile("stack-", ".png", directory)
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        } finally { bitmap.recycle() }
        FileProvider.getUriForFile(context,context.packageName+".towers",file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM,uri)
        clipData = ClipData.newUri(context.contentResolver,"Stack",uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        putExtra(Intent.EXTRA_TEXT,"https://play.google.com/store/apps/details?id=com.stackapp.stack&referrer=utm_source%3Dtower")
    }
    context.startActivity(Intent.createChooser(send,null))
}
