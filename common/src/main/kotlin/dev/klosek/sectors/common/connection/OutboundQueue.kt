package dev.klosek.sectors.common.connection

import io.netty.util.internal.PlatformDependent
import java.util.Queue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

internal class OutboundQueue {
    private val frames: Queue<OutboundFrame> = PlatformDependent.newMpscQueue()
    private val consumer = AtomicBoolean(false)
    val queuedBytes = AtomicLong(0L)
    val drainScheduled = AtomicBoolean(false)

    fun offer(frame: OutboundFrame) {
        // Bytes first: the consumer subtracts them after polling, so it must never see uncounted bytes.
        queuedBytes.addAndGet(frame.frameBytes.toLong())
        frames.offer(frame)
    }

    fun poll(): OutboundFrame? = frames.poll()

    fun isEmpty(): Boolean = frames.isEmpty()

    fun tryAcquireConsumer(): Boolean = consumer.compareAndSet(false, true)

    fun releaseConsumer() {
        consumer.set(false)
    }

    // Called by the consumer once the frame is written or failed.
    fun consumed(frame: OutboundFrame) {
        queuedBytes.addAndGet(-frame.frameBytes.toLong())
    }
}
