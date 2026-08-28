package com.pocketforge.app.terminal

import java.io.File

/**
 * Real process-tree inspection via /proc (no root needed for OWN child processes).
 * Used by the terminal Ctrl+C / stop button: finds children spawned by the shell
 * and SIGKILLs them through the toybox `kill` binary.
 */
object ProcessKiller {

    data class Proc(val pid: Int, val ppid: Int, val comm: String)

    /** Lists all visible processes with their parent pid (parse of /proc/[pid]/stat). */
    fun list(): List<Proc> {
        val out = mutableListOf<Proc>()
        val dir = File("/proc")
        val files = dir.listFiles { f -> f.name.all { it.isDigit() } } ?: return out
        for (f in files) {
            val stat = runCatching { File(f, "stat").readText() }.getOrNull() ?: continue
            // format: pid (comm) state ppid ...
            val open = stat.indexOf('(')
            val close = stat.lastIndexOf(')')
            if (open < 0 || close < open) continue
            val pid = f.name.toIntOrNull() ?: continue
            val comm = stat.substring(open + 1, close)
            val rest = stat.substring(close + 2).split(' ').filter { it.isNotEmpty() }
            // rest[0]=state, rest[1]=ppid
            val ppid = rest.getOrNull(1)?.toIntOrNull() ?: continue
            out += Proc(pid, ppid, comm)
        }
        return out
    }

    /** Direct children of [ppid]. */
    fun childrenOf(ppid: Int): List<Proc> = list().filter { it.ppid == ppid }

    /**
     * Kills the whole subtree rooted at [rootPid] (children first).
     * Returns the number of processes signaled.
     */
    fun killTree(rootPid: Int): Int {
        val all = list()
        val byParent = all.groupBy { it.ppid }
        val toKill = ArrayDeque<Int>()
        toKill.add(rootPid)
        val targets = mutableListOf<Int>()
        while (toKill.isNotEmpty()) {
            val pid = toKill.removeFirst()
            targets += pid
            byParent[pid]?.forEach { toKill.add(it.pid) }
        }
        if (targets.size <= 1) return 0
        val pids = targets.drop(1) // do not kill the shell itself
        return runCatching {
            val pb = ProcessBuilder(listOf("/system/bin/kill", "-9") + pids.map { it.toString() })
            pb.start().waitFor()
            pids.size
        }.getOrDefault(0)
    }
}
