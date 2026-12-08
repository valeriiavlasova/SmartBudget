package pl.edu.finanseosobiste.util

import android.content.Context
import android.net.Uri
import pl.edu.finanseosobiste.data.ExpenseWithCategory
import pl.edu.finanseosobiste.FinanseApplication
import java.io.OutputStream

object DataFiles {
    private fun repository(context: Context)=(context.applicationContext as FinanseApplication).repository
    fun backup(context: Context,output: OutputStream)=repository(context).backup(context,output)
    fun restoreBytes(context: Context,bytes: ByteArray)=repository(context).restoreBytes(context,bytes)
    fun readBackup(context: Context, uri: Uri): ByteArray {
        val bytes=context.contentResolver.openInputStream(uri)!!.use { input ->
            val buffer=java.io.ByteArrayOutputStream();val chunk=ByteArray(8192)
            while(true) { val count=input.read(chunk);if(count<0) break;buffer.write(chunk,0,count);require(buffer.size()<=10*1024*1024) };buffer.toByteArray() }
        require(bytes.size<=10*1024*1024)
        return bytes
    }
    fun restore(context: Context,uri: Uri) = restoreBytes(context,readBackup(context,uri))
    fun csv(rows: List<ExpenseWithCategory>, currency: String, output: OutputStream,headers: List<String> = listOf("Date","Title","Category","Amount","Currency","Note")) {
        fun quote(text: String): String {
            val safe=if(text.trimStart().firstOrNull() in listOf('=','+','-','@','\t','\r')) "'"+text else text
            return "\""+safe.replace("\"","\"\"")+"\""
        }
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("\uFEFF"+headers.joinToString(",") { quote(it) }+"\r\n")
            for(row in rows) writer.write(listOf(java.time.Instant.ofEpochMilli(row.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString(),row.title,row.categoryName,Money.input(row.amount),currency,row.note).joinToString(",") { quote(it) }+"\r\n")
        }
    }
    fun pdf(rows: List<ExpenseWithCategory>, currency: String, output: OutputStream,title: String="SmartBudget",summary: String="") {
        val document=android.graphics.pdf.PdfDocument()
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize=11f }
        var page: android.graphics.pdf.PdfDocument.Page?=null
        var y=0f;var pageNumber=0
        fun nextPage() {
            page?.let { document.finishPage(it) }
            page=document.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,++pageNumber).create())
            y=42f;paint.textSize=17f;page!!.canvas.drawText(title,32f,y,paint);paint.textSize=11f;y+=26
        }
        fun line(text: String) {
            // Wrap by measured characters, including long unbroken titles.
            var rest=text.replace("\r", " ").replace("\n", " ")
            do {
                if(page==null || y>804) nextPage()
                val count=paint.breakText(rest,true,530f,null).coerceAtLeast(1).coerceAtMost(rest.length)
                page!!.canvas.drawText(rest.take(count),32f,y,paint);y+=16
                rest=rest.drop(count)
            } while(rest.isNotEmpty())
        }
        try {
            nextPage()
            line(summary)
            for(row in rows) {
                y+=8;line("${BudgetLimitCalculator.formatDate(row.timestamp)} · ${row.title}")
                line("${row.categoryName} · ${Money.input(row.amount)} $currency")
                if(row.note.isNotBlank()) line(row.note)
            }
            page?.let { document.finishPage(it) };page=null;document.writeTo(output)
        } finally { page?.let { document.finishPage(it) }; document.close() }
    }
}
