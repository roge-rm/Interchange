package com.rm.interchange.server

import com.rm.interchange.net.Message
import com.rm.interchange.net.Wire
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.Region
import com.rm.interchange.sim.Save
import com.rm.interchange.sim.World
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class WebSocketTest {
    @Test
    fun browserAndTcpPlayersJoinTheSameHost() {
        val runner = GameThread({ World(NewGame(64, 64, 7, 1930, Region.MIXED, towns = 2, industries = 2, rivals = 0)) })
        val host = Host(runner, "Test", port = 0, hostName = "Host", announce = false)
        runner.start()
        host.start()
        try {
            val tcp = Remote.join("127.0.0.1", host.port, Message.Hello(Wire.PROTOCOL, "tcp", "Tess", "", Message.NEW_COMPANY))
            try {
                val messages = LinkedBlockingQueue<Message>()
                val ws = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(
                    URI("ws://127.0.0.1:${host.webSocketPort}/"),
                    object : WebSocket.Listener {
                        private val data = ByteArrayOutputStream()

                        override fun onBinary(socket: WebSocket, bytes: ByteBuffer, last: Boolean): java.util.concurrent.CompletionStage<*>? {
                            val part = ByteArray(bytes.remaining())
                            bytes.get(part)
                            data.write(part)
                            if (last) {
                                messages.add(Wire.decode(data.toByteArray()))
                                data.reset()
                            }
                            socket.request(1)
                            return null
                        }
                    },
                ).get(10, TimeUnit.SECONDS)
                try {
                    val hello = Wire.encode(Message.Hello(Wire.PROTOCOL, "ws", "Wes", "", Message.SPECTATE))
                    val middle = hello.size / 2
                    ws.sendBinary(ByteBuffer.wrap(hello, 0, middle), false).get(10, TimeUnit.SECONDS)
                    ws.sendBinary(ByteBuffer.wrap(hello, middle, hello.size - middle), true).get(10, TimeUnit.SECONDS)
                    val welcome = messages.until<Message.Welcome>()
                    assertEquals(64, Save.read(welcome.save).width)
                    assertEquals(-1, welcome.company)
                    assertEquals(setOf("Host", "Tess", "Wes"), messages.until<Message.Players>().players.map { it.name }.toSet())
                    tcp.say("Across both transports")
                    assertEquals("Across both transports", messages.until<Message.Chat> { it.text.isNotEmpty() }.text)
                } finally {
                    ws.abort()
                }
            } finally {
                tcp.leave()
            }
        } finally {
            host.stop()
            runner.stop()
        }
    }

    private inline fun <reified T : Message> LinkedBlockingQueue<Message>.until(matches: (T) -> Boolean = { true }): T {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (true) {
            val wait = deadline - System.nanoTime()
            val message = poll(wait.coerceAtLeast(0), TimeUnit.NANOSECONDS) ?: error("no ${T::class.simpleName} from server")
            if (message is T && matches(message)) return message
        }
    }
}
