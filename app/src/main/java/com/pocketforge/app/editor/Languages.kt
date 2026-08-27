package com.pocketforge.app.editor

import com.pocketforge.app.core.common.PathUtils

/**
 * Language registry for the code editor (spec §12): Kotlin, Java, C, C++, Python,
 * JavaScript, TypeScript, HTML, CSS, JSON, XML, Markdown, SQL, Shell + generic.
 * Rule-based tokenization keeps highlighting fast on large files.
 */
data class LanguageDef(
    val id: String,
    val displayName: String,
    val lineComment: String? = null,
    val blockComment: Pair<String, String>? = null,
    val keywords: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val strings: List<Regex> = listOf(Regex("\"(\\\\.|[^\"\\\\])*\""), Regex("'(\\\\.|[^'\\\\])*'")),
    val numbers: Regex = Regex("""\b(0[xX][0-9a-fA-F_]+|\d[\d_]*(\.\d+)?([eE][+-]?\d+)?[fFlLdD]?)\b"""),
    val annotations: Regex? = Regex("""@[\w.]+"""),
    val constantWords: Set<String> = emptySet(),
    /** HTML/XML tag regex with named group emphasis; null for non-markup langs. */
    val markupTags: Regex? = null,
) {
    companion object {
        private val C_LIKE_NUM = Regex("""\b(0[xX][0-9a-fA-F]+|\d[\d']*(\.\d+)?([eE][+-]?\d+)?[fFuUlL]*)\b""")

        private fun kw(vararg words: String) = words.toSet()

        val KOTLIN = LanguageDef(
            id = "kotlin", displayName = "Kotlin", lineComment = "//",
            blockComment = "/*" to "*/",
            keywords = kw(
                "package", "import", "class", "object", "interface", "fun", "val", "var", "if", "else", "when",
                "for", "while", "do", "return", "is", "in", "!in", "as", "break", "continue", "try", "catch",
                "finally", "throw", "suspend", "override", "open", "abstract", "sealed", "data", "enum", "companion",
                "init", "constructor", "this", "super", "null", "true", "false", "private", "internal", "public",
                "protected", "lateinit", "const", "by", "get", "set", "operator", "inline", "crossinline", "reified",
                "typealias", "where", "out", "vararg", "annotation", "infix", "external", "expect", "actual"
            ),
            types = kw("Int", "Long", "Short", "Byte", "Float", "Double", "Boolean", "Char", "String", "Unit", "Any", "Nothing", "List", "Map", "Set", "MutableList", "MutableMap", "MutableSet", "Flow", "Pair", "Triple", "Sequence"),
            numbers = C_LIKE_NUM,
            annotations = Regex("""@[\w:]+"""),
        )

        val JAVA = LanguageDef(
            id = "java", displayName = "Java", lineComment = "//",
            blockComment = "/*" to "*/",
            keywords = kw(
                "package", "import", "class", "interface", "enum", "record", "extends", "implements", "public",
                "private", "protected", "static", "final", "abstract", "synchronized", "volatile", "transient",
                "native", "strictfp", "if", "else", "switch", "case", "default", "for", "while", "do", "break",
                "continue", "return", "try", "catch", "finally", "throw", "throws", "new", "this", "super",
                "instanceof", "null", "true", "false", "var", "sealed", "permits", "yield"
            ),
            types = kw("int", "long", "short", "byte", "float", "double", "boolean", "char", "void", "String", "Integer", "Long", "Double", "Boolean", "Object", "List", "Map", "Set"),
            numbers = C_LIKE_NUM,
            annotations = Regex("""@[\w]+"""),
        )

        private val C_COMMON = kw(
            "auto", "break", "case", "const", "continue", "default", "do", "else", "enum", "extern", "for",
            "goto", "if", "register", "return", "sizeof", "static", "struct", "switch", "typedef", "union",
            "volatile", "while", "inline", "restrict", "NULL", "true", "false"
        )

        val C = LanguageDef(
            id = "c", displayName = "C", lineComment = "//", blockComment = "/*" to "*/",
            keywords = C_COMMON + kw("char", "double", "float", "int", "long", "short", "signed", "unsigned", "void", "_Bool", "size_t"),
            types = kw("int8_t", "int16_t", "int32_t", "int64_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t", "size_t", "ssize_t", "FILE"),
            numbers = C_LIKE_NUM,
        )

        val CPP = LanguageDef(
            id = "cpp", displayName = "C++", lineComment = "//", blockComment = "/*" to "*/",
            keywords = C_COMMON + kw(
                "class", "namespace", "template", "typename", "using", "public", "private", "protected",
                "virtual", "override", "final", "new", "delete", "this", "operator", "friend", "try", "catch",
                "throw", "explicit", "constexpr", "consteval", "nullptr", "decltype", "auto", "concept",
                "requires", "export", "module", "import", "co_await", "co_yield", "co_return"
            ),
            types = kw("std", "string", "vector", "map", "set", "unordered_map", "shared_ptr", "unique_ptr", "optional", "variant", "size_t", "uint32_t", "int32_t"),
            numbers = C_LIKE_NUM,
        )

        val PYTHON = LanguageDef(
            id = "python", displayName = "Python", lineComment = "#",
            keywords = kw(
                "def", "class", "if", "elif", "else", "for", "while", "break", "continue", "return", "import",
                "from", "as", "with", "try", "except", "finally", "raise", "lambda", "global", "nonlocal",
                "pass", "yield", "assert", "async", "await", "del", "in", "is", "not", "and", "or", "None",
                "True", "False", "match", "case"
            ),
            types = kw("int", "float", "str", "bool", "list", "dict", "set", "tuple", "bytes", "object", "type", "self", "cls"),
            strings = listOf(
                Regex("\"\"\"(\\\\.|[^\\\\])*?\"\"\"", RegexOption.DOT_MATCHES_ALL),
                Regex("'''(\\\\.|[^\\\\])*?'''", RegexOption.DOT_MATCHES_ALL),
                Regex("f?\"(\\\\.|[^\"\\\\])*\""),
                Regex("f?'(\\\\.|[^'\\\\])*'"),
            ),
            annotations = Regex("""@[\w.]+"""),
        )

        val JAVASCRIPT = LanguageDef(
            id = "javascript", displayName = "JavaScript", lineComment = "//", blockComment = "/*" to "*/",
            keywords = kw(
                "function", "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break",
                "continue", "var", "let", "const", "class", "extends", "super", "this", "new", "delete",
                "typeof", "instanceof", "in", "of", "try", "catch", "finally", "throw", "async", "await",
                "yield", "import", "export", "from", "null", "undefined", "true", "false", "static", "get", "set"
            ),
            types = kw("Object", "Array", "String", "Number", "Boolean", "Promise", "Map", "Set", "Symbol", "BigInt", "console", "document", "window", "globalThis"),
            numbers = C_LIKE_NUM,
        )

        val TYPESCRIPT = LanguageDef(
            id = "typescript", displayName = "TypeScript",
            keywords = JAVASCRIPT.keywords + kw("interface", "type", "implements", "namespace", "declare", "enum", "abstract", "readonly", "keyof", "infer", "never", "unknown", "any", "void", "public", "private", "protected", "as", "satisfies"),
            types = JAVASCRIPT.types + kw("Partial", "Required", "Readonly", "Record", "Pick", "Omit", "Union"),
            lineComment = "//", blockComment = "/*" to "*/",
        )

        val HTML = LanguageDef(
            id = "html", displayName = "HTML",
            strings = listOf(Regex("\"[^\"\\n]*\""), Regex("'[^'\\n]*'")),
            markupTags = Regex("""</?[a-zA-Z][a-zA-Z0-9-]*"""),
            keywords = emptySet(),
        )

        val CSS = LanguageDef(
            id = "css", displayName = "CSS", lineComment = null, blockComment = "/*" to "*/",
            keywords = kw("important", "media", "supports", "keyframes", "import", "root", "hover", "focus", "active", "before", "after"),
            strings = listOf(Regex("\"[^\"\\n]*\""), Regex("'[^'\\n]*'")),
        )

        val JSON = LanguageDef(
            id = "json", displayName = "JSON",
            strings = listOf(Regex("\"(\\\\.|[^\"\\\\])*\"")),
            keywords = kw("true", "false", "null"),
        )

        val XML = LanguageDef(
            id = "xml", displayName = "XML",
            strings = listOf(Regex("\"[^\"\\n]*\""), Regex("'[^'\\n]*'")),
            markupTags = Regex("""</?[\w:.-]+"""),
        )

        val MARKDOWN = LanguageDef(
            id = "markdown", displayName = "Markdown",
            strings = listOf(Regex("`[^`\\n]+`"), Regex("```[\\s\\S]*?```")),
            keywords = setOf("#", "##", "###", "-", "*", ">", "[", "]"),
            numbers = Regex("""\b\d+\b"""),
        )

        val SQL = LanguageDef(
            id = "sql", displayName = "SQL", lineComment = "--", blockComment = "/*" to "*/",
            keywords = kw(
                "select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create",
                "table", "drop", "alter", "add", "index", "view", "join", "inner", "left", "right", "outer",
                "on", "group", "by", "order", "having", "limit", "offset", "as", "and", "or", "not", "null",
                "primary", "key", "foreign", "references", "unique", "default", "distinct", "count", "sum",
                "avg", "min", "max", "asc", "desc", "with", "union", "all", "exists", "between", "like", "in",
                "begin", "commit", "rollback", "pragma"
            ),
            types = kw("int", "integer", "text", "varchar", "char", "real", "float", "double", "boolean", "blob", "timestamp", "datetime", "date"),
        )

        val SHELL = LanguageDef(
            id = "shell", displayName = "Shell", lineComment = "#",
            keywords = kw(
                "if", "then", "else", "elif", "fi", "for", "while", "do", "done", "case", "esac", "in",
                "function", "return", "exit", "local", "export", "source", "echo", "cd", "pwd", "read",
                "shift", "trap", "eval", "exec", "set", "unset", "true", "false"
            ),
        )

        private val BY_EXT: Map<String, LanguageDef> = mapOf(
            "kt" to KOTLIN, "kts" to KOTLIN,
            "java" to JAVA,
            "c" to C, "h" to C,
            "cpp" to CPP, "cc" to CPP, "cxx" to CPP, "hpp" to CPP, "hxx" to CPP,
            "py" to PYTHON,
            "js" to JAVASCRIPT, "jsx" to JAVASCRIPT, "mjs" to JAVASCRIPT,
            "ts" to TYPESCRIPT, "tsx" to TYPESCRIPT,
            "html" to HTML, "htm" to HTML,
            "css" to CSS, "scss" to CSS, "less" to CSS,
            "json" to JSON,
            "xml" to XML,
            "md" to MARKDOWN,
            "sql" to SQL,
            "sh" to SHELL, "bash" to SHELL,
            "gradle" to KOTLIN,
            "yml" to SHELL, "yaml" to SHELL,
            "properties" to SHELL,
        )

        fun forFile(fileName: String): LanguageDef =
            BY_EXT[PathUtils.extension(fileName)] ?: PLAIN

        val PLAIN = LanguageDef(id = "plain", displayName = "Plain", keywords = emptySet())
        val ALL = listOf(KOTLIN, JAVA, C, CPP, PYTHON, JAVASCRIPT, TYPESCRIPT, HTML, CSS, JSON, XML, MARKDOWN, SQL, SHELL)
    }
}
