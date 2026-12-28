package com.omnivault.explorer.tools

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast

/** Prints plain text, code, JSON, CSV, or Markdown through Android's native Print framework. */
object PrintHelperUtils {
    fun printTextDocument(context: Context, jobTitle: String, content: String, isHtml: Boolean = false) {
        try {
            val webView = WebView(context)
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                    val adapter = view.createPrintDocumentAdapter(jobTitle)
                    printManager.print(jobTitle, adapter, PrintAttributes.Builder().build())
                }
            }
            val html = if (isHtml) {
                content
            } else {
                val escaped = content.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                "<html><head><meta charset='utf-8'><style>body{font-family:monospace;font-size:11px;white-space:pre-wrap;padding:18px;}</style></head><body><h3>$jobTitle</h3><pre>$escaped</pre></body></html>"
            }
            webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        } catch (t: Throwable) {
            Toast.makeText(context, "Print failed: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
