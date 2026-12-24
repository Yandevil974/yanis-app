package com.yanis.arc.data

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TaskQueueTest {
    @Before fun setUp() { TaskQueue.fadeMs = 60_000L; TaskQueue.reset() }

    @Test fun toldTaskLeavesTheScreenButUnheardOneStays() {
        TaskQueue.fadeMs = 50L
        val done = CountDownLatch(2)
        TaskQueue.start("Claude", { true to "réponse" }) { done.countDown() }
        TaskQueue.start("Web", { true to "autre" }) { done.countDown() }
        assertTrue(done.await(3, TimeUnit.SECONDS))
        assertFalse(TaskQueue.finishedSentence(setOf("Claude")).contains("Claude"))
        TaskQueue.heard("Claude")
        val end = System.currentTimeMillis() + 3_000
        while (TaskQueue.tasks.value.size > 1 && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(listOf("Web"), TaskQueue.tasks.value.map { it.title })
    }

    @Test fun finishedTaskBecomesReadyThenHeard() {
        val done = CountDownLatch(1)
        TaskQueue.start("Créneau sport", { true to "Demain 18h libre" }) { done.countDown() }
        assertTrue(done.await(3, TimeUnit.SECONDS))
        assertEquals(TaskQueue.State.READY, TaskQueue.tasks.value.single().state)
        assertTrue(TaskQueue.finishedSentence().contains("Créneau sport"))
        assertTrue(TaskQueue.results().contains("Demain 18h libre"))
        assertEquals(TaskQueue.State.HEARD, TaskQueue.tasks.value.single().state)
    }

    @Test fun clearStopsEverythingAndIgnoresLateResults() {
        val gate = CountDownLatch(1)
        val finished = CountDownLatch(1)
        var called = false
        TaskQueue.start("Lente", { gate.await(3, TimeUnit.SECONDS); true to "tard" }) { called = true }
        assertEquals(1, TaskQueue.runningCount())
        assertEquals("Tout est effacé.", TaskQueue.clear())
        gate.countDown(); Thread.sleep(300); finished.countDown()
        assertTrue(TaskQueue.tasks.value.isEmpty())
        assertFalse(called)
    }

    @Test fun cancelRemovesLastRunningTask() {
        val gate = CountDownLatch(1)
        TaskQueue.start("A", { gate.await(3, TimeUnit.SECONDS); true to "a" })
        TaskQueue.start("B", { gate.await(3, TimeUnit.SECONDS); true to "b" })
        assertTrue(TaskQueue.cancel().contains("B"))
        assertEquals(listOf("A"), TaskQueue.tasks.value.map { it.title })
        gate.countDown()
    }

    @Test fun limitsRunningTasksAndReportsStatus() {
        val gate = CountDownLatch(1)
        repeat(TaskQueue.MAX_RUNNING) { TaskQueue.start("T$it", { gate.await(3, TimeUnit.SECONDS); true to "x" }) }
        assertTrue(TaskQueue.start("Trop", { true to "x" }).contains("déjà"))
        assertTrue(TaskQueue.status().contains("en cours"))
        gate.countDown()
    }

    @Test fun failureIsReported() {
        val done = CountDownLatch(1)
        TaskQueue.start("Web", { throw IllegalStateException("réseau") }) { done.countDown() }
        assertTrue(done.await(3, TimeUnit.SECONDS))
        assertEquals(TaskQueue.State.FAILED, TaskQueue.tasks.value.single().state)
        assertTrue(TaskQueue.finishedSentence().contains("pas abouti"))
    }

    @Test fun emptyStatus() = assertEquals("Aucune tâche en cours.", TaskQueue.status())

    @Test fun theAnswerIsFoundHoweverItIsAsked() {
        TaskQueue.reset()
        val done = java.util.concurrent.CountDownLatch(1)
        TaskQueue.start("Claude", { true to "Le train." }) { done.countDown() }
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(TaskQueue.results("la réponse de Claude").contains("Le train."))
        assertEquals(com.yanis.arc.ui.hud.HoloLook.Look.GUARDIAN, com.yanis.arc.ui.hud.HoloLook.parse("guardian"))
        assertEquals(com.yanis.arc.ui.hud.HoloLook.Look.CURRENT, com.yanis.arc.ui.hud.HoloLook.parse(null))
    }
}
