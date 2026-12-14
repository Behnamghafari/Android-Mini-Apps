package ir.behnamghafari.developerkeyboard

internal data class CodeSnippet(
    val title: String,
    val text: String,
    val preview: String = text.replace("\n", " ").replace(Regex("\\s+"), " ").trim().take(42)
)

internal object CodeSnippets {
    val categories = listOf("نمادها", "عمومی", "Kotlin", "JavaScript", "HTML")

    private val snippets = listOf(
        CodeSnippet("=>", "=>", "فلش"),
        CodeSnippet("===", "===", "برابری دقیق"),
        CodeSnippet("!==", "!==", "نابرابری دقیق"),
        CodeSnippet("?.", "?.", "دسترسی امن"),
        CodeSnippet("!!", "!!", "non-null"),
        CodeSnippet("::", "::", "reference"),
        CodeSnippet("->", "->", "فلش"),
        CodeSnippet("&&", "&&", "AND"),
        CodeSnippet("||", "||", "OR"),
        CodeSnippet("+=", "+=", "جمع و انتساب"),
        CodeSnippet("-=", "-=", "تفریق و انتساب"),
        CodeSnippet("??", "??", "nullish"),
        CodeSnippet("!=", "!=", "نابرابر"),
        CodeSnippet("<=", "<=", "کوچک‌تر یا مساوی"),
        CodeSnippet(">=", ">=", "بزرگ‌تر یا مساوی"),
        CodeSnippet("...", "...", "spread"),
        CodeSnippet("//", "//", "کامنت"),
        CodeSnippet("/* */", "/*  */", "کامنت چندخطی"),
        CodeSnippet("</>", "</>", "تگ"),
        CodeSnippet("()", "()", "پرانتز"),
        CodeSnippet("{}", "{}", "آکولاد"),
        CodeSnippet("[]", "[]", "آرایه"),

        CodeSnippet("TODO", "// TODO: ", "یادداشت برای بعد"),
        CodeSnippet("Log", "Log.d(TAG, \"\")", "لاگ اندروید"),
        CodeSnippet("Console", "console.log()", "چاپ در کنسول"),
        CodeSnippet("JSON", "JSON.stringify()", "تبدیل به JSON"),

        CodeSnippet("main", "fun main() {\n    \n}", "تابع اصلی"),
        CodeSnippet("fun", "fun name() {\n    \n}", "تابع"),
        CodeSnippet("if", "if (condition) {\n    \n}", "شرط"),
        CodeSnippet("when", "when (value) {\n    else -> { }\n}", "شرط چندحالته"),
        CodeSnippet("for", "for (item in items) {\n    \n}", "حلقه for"),
        CodeSnippet("try/catch", "try {\n    \n} catch (e: Exception) {\n    \n}", "مدیریت خطا"),
        CodeSnippet("class", "class ClassName {\n    \n}", "کلاس"),

        CodeSnippet("function", "function name() {\n    \n}", "تابع"),
        CodeSnippet("arrow", "const name = () => {\n    \n}", "تابع فلشی"),
        CodeSnippet("async", "async function name() {\n    \n}", "تابع async"),
        CodeSnippet("if", "if (condition) {\n    \n}", "شرط"),
        CodeSnippet("for", "for (const item of items) {\n    \n}", "حلقه for..of"),
        CodeSnippet("try/catch", "try {\n    \n} catch (error) {\n    \n}", "مدیریت خطا"),
        CodeSnippet("import", "import {  } from \"\";", "وارد کردن ماژول"),

        CodeSnippet("DOCTYPE", "<!DOCTYPE html>", "نوع سند"),
        CodeSnippet("div", "<div>\n    \n</div>", "بخش صفحه"),
        CodeSnippet("button", "<button type=\"button\"></button>", "دکمه"),
        CodeSnippet("input", "<input type=\"text\" />", "ورودی متن"),
        CodeSnippet("link", "<link rel=\"stylesheet\" href=\"style.css\" />", "فایل CSS"),
        CodeSnippet("script", "<script src=\"app.js\"></script>", "فایل JavaScript"),
        CodeSnippet("HTML page", "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n    <meta charset=\"UTF-8\">\n    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n    <title></title>\n</head>\n<body>\n    \n</body>\n</html>", "قالب کامل صفحه")
    )

    fun inCategory(category: String): List<CodeSnippet> {
        val range = when (category) {
            "نمادها" -> 0..21
            "عمومی" -> 22..25
            "Kotlin" -> 26..32
            "JavaScript" -> 33..39
            "HTML" -> 40..46
            else -> return emptyList()
        }
        return snippets.slice(range)
    }
}
