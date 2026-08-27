package com.pocketforge.app.data.repo

import com.pocketforge.app.core.common.PathUtils
import java.io.File

/**
 * Real file templates applied on project creation (spec §10).
 * Each template creates working starter code — no placeholders.
 */
object TemplateScaffold {

    val TEMPLATES = listOf(
        "basic", "python", "web", "node", "kotlin", "c", "cpp", "shell", "empty"
    )

    fun apply(dir: File, template: String, projectName: String) {
        when (template.lowercase()) {
            "python" -> python(dir, projectName)
            "web" -> web(dir, projectName)
            "node" -> node(dir, projectName)
            "kotlin" -> kotlinScript(dir, projectName)
            "c" -> c(dir, projectName)
            "cpp" -> cpp(dir, projectName)
            "shell" -> shell(dir, projectName)
            "basic" -> basic(dir, projectName)
            else -> Unit // empty
        }
        // Common docs
        File(dir, "README.md").writeText(
            "# $projectName\n\nCreated with PocketForge.\n"
        )
        File(dir, ".gitignore").writeText("build/\n.gradle/\n.idea/\n__pycache__/\nnode_modules/\n*.log\n.DS_Store\n")
    }

    private fun basic(dir: File, name: String) {
        File(dir, "notes.md").writeText("# $name\n\n- Start editing files under the Explorer.\n- Open Terminal to run commands.\n- Ask the Agent to modify this project.\n")
    }

    private fun python(dir: File, name: String) {
        File(dir, "main.py").writeText(
            """#!/usr/bin/env python3
# $name — entry point
def main():
    print("Hello from $name!")

if __name__ == "__main__":
    main()
""".trimIndent()
        )
        File(dir, "requirements.txt").writeText("# add dependencies here\n")
    }

    private fun web(dir: File, name: String) {
        File(dir, "index.html").writeText(
            """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>$name</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <main>
    <h1>$name</h1>
    <p>Edit <code>index.html</code> to get started.</p>
  </main>
  <script src="script.js"></script>
</body>
</html>
""".trimIndent()
        )
        File(dir, "style.css").writeText(
            """:root { color-scheme: dark; }
body { font-family: system-ui, sans-serif; background: #0e0f13; color: #e8e9ee;
       display: grid; place-items: center; min-height: 100vh; margin: 0; }
h1 { background: linear-gradient(90deg, #7c5cff, #00e5a0);
     -webkit-background-clip: text; background-clip: text; color: transparent; }
""".trimIndent()
        )
        File(dir, "script.js").writeText("console.log('$name ready');\n")
    }

    private fun node(dir: File, name: String) {
        File(dir, "package.json").writeText(
            """{
  "name": "${name.lowercase().replace(Regex("[^a-z0-9-]"), "-")}",
  "version": "1.0.0",
  "private": true,
  "main": "index.js",
  "scripts": { "start": "node index.js" }
}
""".trimIndent()
        )
        File(dir, "index.js").writeText("console.log('Hello from $name');\n")
    }

    private fun kotlinScript(dir: File, name: String) {
        File(dir, "Main.kt").writeText(
            """fun main() {
    println("Hello from $name!")
}
""".trimIndent()
        )
    }

    private fun c(dir: File, name: String) {
        File(dir, "main.c").writeText(
            """#include <stdio.h>

int main(void) {
    printf("Hello from $name!\n");
    return 0;
}
""".trimIndent()
        )
        File(dir, "Makefile").writeText(
            """CC = cc
CFLAGS = -Wall -Wextra

main: main.c
	\$(CC) \$(CFLAGS) -o main main.c

clean:
	rm -f main
""".trimIndent()
        )
    }

    private fun cpp(dir: File, name: String) {
        File(dir, "main.cpp").writeText(
            """#include <iostream>

int main() {
    std::cout << "Hello from $name!" << std::endl;
    return 0;
}
""".trimIndent()
        )
    }

    private fun shell(dir: File, name: String) {
        val f = File(dir, "run.sh")
        f.writeText(
            """#!/system/bin/sh
# $name
echo "Hello from $name"
""".trimIndent()
        )
        try { f.setExecutable(true) } catch (_: Exception) {}
    }

    fun templateDisplayName(template: String): String = when (template) {
        "python" -> "Python"
        "web" -> "HTML/CSS/JS"
        "node" -> "Node.js"
        "kotlin" -> "Kotlin"
        "c" -> "C (Make)"
        "cpp" -> "C++"
        "shell" -> "Shell"
        "basic" -> "Basic"
        else -> "Empty"
    }

    fun languageFor(template: String): String = when (template) {
        "python" -> "Python"
        "web" -> "Web"
        "node" -> "JavaScript"
        "kotlin" -> "Kotlin"
        "c" -> "C"
        "cpp" -> "C++"
        "shell" -> "Shell"
        else -> "Mixed"
    }
}
