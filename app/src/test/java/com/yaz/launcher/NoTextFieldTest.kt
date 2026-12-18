package com.yaz.launcher

import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Rule 37 (requests.md point 61, ui-rules 37: a text has one owner): Launcher has no text field, no typed search (the user, 2026-10-31), so no text
// has two owners and no action of Android's text toolbar (paste, cut, select all, delete) has a field to act on. The app's own code, every file of
// app/src/main outside ui/component and ui/glass (the kit's copies, whose SearchPill and DialogNameField are not called from here), declares no
// BasicTextField, TextField, OutlinedTextField or EditText and calls neither kit field: one added later fails here, and its tests of rule 37 (the
// toolbar's actions on each field, empty and with text) are then owed. Comments are stripped first: a word in a comment is no declaration.
// The files are found as Store's ManifestTest finds the merged manifest, through com/android/tools/test_config.properties
// (android_merged_manifest), the module's folder being the parent of the build/ folder that holds it.
// https://raw.githubusercontent.com/213YaZ786/Store/main/app/src/test/java/com/yaz/store/ManifestTest.kt#L17-L31
// not ported: attr (platform: no manifest attribute is read here)
class NoTextFieldTest {

    private fun merged(): File {
        val props = Properties()
        val stream = javaClass.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties")
        assertNotNull("test_config.properties missing", stream)
        stream!!.use { props.load(it) }
        return File(props.getProperty("android_merged_manifest"))
    }

    // The module's folder: the merged manifest sits under its build/ folder.
    private fun module(): File {
        var dir: File? = merged().absoluteFile
        while (dir != null && dir.name != "build") dir = dir.parentFile
        return dir!!.parentFile
    }

    // The app's own sources: the module's main source set less the kit's two folders.
    private fun appCode(): List<File> {
        val root = File(module(), "src/main")
        assertTrue("no source folder at ${root.name}", root.isDirectory)
        return root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filterNot { it.invariantSeparatorsPath.contains("/ui/component/") || it.invariantSeparatorsPath.contains("/ui/glass/") }
            .toList()
    }

    // The code without its comments (/* ... */ whole, // to the end of the line).
    private fun withoutComments(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").replace(Regex("//[^\\n]*"), " ")

    private val fields = Regex("\\b(BasicTextField|BasicSecureTextField|TextField|OutlinedTextField|EditText|AppCompatEditText|TextInputEditText)\\b")
    private val kitFields = Regex("\\b(SearchPill|DialogNameField)\\s*\\(")

    private fun found(code: List<File>, pattern: Regex): List<String> = code.flatMap { file ->
        withoutComments(file.readText()).lineSequence().mapIndexedNotNull { i, line ->
            if (pattern.containsMatchIn(line)) "${file.name}:${i + 1}: ${line.trim()}" else null
        }.toList()
    }

    // The control: the check sees a field where there is one (a check that finds nothing could be one that sees nothing), and none in a comment.
    @Test
    fun theCheckSeesAFieldAndNotAComment() {
        val sample = "// a TextField here\n/* BasicTextField */\nval a = 1\nOutlinedTextField(state)\nval b = EditText(context)\nSearchPill(x)"
        val lines = withoutComments(sample).lines()
        assertEquals(listOf(3, 4), lines.mapIndexedNotNull { i, line -> if (fields.containsMatchIn(line)) i else null })
        assertTrue(lines.any { kitFields.containsMatchIn(it) })
    }

    @Test
    fun theSourcesAreRead() {
        val code = appCode()
        assertTrue("only ${code.size} source files read", code.size > 40)
        assertTrue(code.none { it.invariantSeparatorsPath.contains("/ui/component/") })
        assertTrue(code.any { it.name == "HomeScreen.kt" })
    }

    @Test
    fun theAppDeclaresNoTextField() {
        val hits = found(appCode(), fields)
        assertTrue("a text field in the app's own code: \n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun theAppCallsNeitherTheKitsSearchPillNorItsNameField() {
        val hits = found(appCode(), kitFields)
        assertTrue("the kit's text field called from the app: \n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
