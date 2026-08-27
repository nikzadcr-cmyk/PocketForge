package com.pocketforge.app

import com.google.common.truth.Truth.assertThat
import com.pocketforge.app.core.common.PathUtils
import org.junit.Test
import java.io.File

class PathUtilsTest {

    @Test
    fun `normalize collapses dot segments`() {
        assertThat(PathUtils.normalize("/a/b/../c")).isEqualTo("a/c")
        assertThat(PathUtils.normalize("a/./b/")).isEqualTo("a/b")
        assertThat(PathUtils.normalize("../../etc/passwd")).isEqualTo("../../etc/passwd")
    }

    @Test
    fun `isInside detects escapes`() {
        val root = File("/data/user/0/app/files/workspace/proj")
        assertThat(PathUtils.isInside(root, File("/data/user/0/app/files/workspace/proj/src/Main.kt"))).isTrue()
        assertThat(PathUtils.isInside(root, File("/data/user/0/app/files/workspace/proj"))).isTrue()
        assertThat(PathUtils.isInside(root, File("/data/user/0/app/files/workspace/other"))).isFalse()
        assertThat(PathUtils.isInside(root, File("/data/user/0/app/files/workspace/proj2"))).isFalse()
    }

    @Test
    fun `relativeTo strips root`() {
        val root = File("/w/proj")
        assertThat(PathUtils.relativeTo(root, File("/w/proj/src/main.kt"))).isEqualTo("src/main.kt")
        assertThat(PathUtils.relativeTo(root, File("/w/proj"))).isEmpty()
        assertThat(PathUtils.relativeTo(root, File("/etc/passwd"))).isNull()
    }

    @Test
    fun `isEditable accepts code files and rejects binaries`() {
        assertThat(PathUtils.isEditable("main.kt")).isTrue()
        assertThat(PathUtils.isEditable("Makefile")).isTrue()
        assertThat(PathUtils.isEditable(".gitignore")).isTrue()
        assertThat(PathUtils.isEditable("photo.png")).isFalse()
    }

    @Test
    fun `sizeText formats`() {
        assertThat(PathUtils.sizeText(512)).isEqualTo("512 B")
        assertThat(PathUtils.sizeText(2048)).isEqualTo("2.0 KB")
    }
}
