package dev.klosek.sectors.backend.infra.api.packet

import dev.klosek.sectors.common.connection.Connection
import dev.klosek.sectors.common.connection.MessageHandler
import dev.klosek.sectors.common.connection.PacketHandlers
import dev.klosek.sectors.common.connection.RequestHandler
import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.MessageType
import dev.klosek.sectors.common.protocol.PacketTypes
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.protocol.RequestType
import java.lang.invoke.LambdaMetafactory
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.util.concurrent.CompletableFuture
import java.util.function.BiConsumer
import java.util.function.BiFunction
import java.util.function.Consumer
import java.util.function.Function
import kotlin.reflect.KClass
import kotlin.reflect.jvm.kotlinFunction

/** Builds the handler table from the [PacketHandler] methods of the controllers; fails on the first broken rule. */
class PacketHandlerScanner(private val packets: PacketTypes) {
    private val lookup = MethodHandles.lookup()

    @Suppress("UNCHECKED_CAST")
    fun scan(controllers: Collection<Any>): PacketHandlers {
        val builder = PacketHandlers.Builder(packets)
        val handlerNameByPacket = HashMap<Class<*>, String>()
        for (controller in controllers) {
            for (method in controller.javaClass.declaredMethods) {
                if (!method.isAnnotationPresent(PacketHandler::class.java)) continue
                val name = "${method.declaringClass.name}.${method.name}"
                check(Modifier.isPublic(method.modifiers)) { "$name must be public" }
                check(method.kotlinFunction?.isSuspend != true) { "$name must not be suspend" }
                val parameters = method.parameterTypes
                check(parameters.size == 1 || parameters.size == 2 && parameters[1] == Connection::class.java) {
                    "$name must take (packet) or (packet, Connection)"
                }
                val packet = checkNotNull(packets.byClass(parameters[0])) {
                    "$name takes ${parameters[0].name}, which is not in the packet catalog"
                }
                val previous = handlerNameByPacket.put(parameters[0], name)
                check(previous == null) { "$name and $previous both handle ${parameters[0].name}" }
                when (packet) {
                    is RequestType<*, *> -> builder.onRequest(
                        type = packet.requestClass.kotlin as KClass<Request<Any>>,
                        handler = requestHandler(controller = controller, method = method, returnsFuture = returnsFuture(name = name, method = method, packet = packet)),
                    )

                    is MessageType<*> -> {
                        check(method.returnType == Void.TYPE) { "$name must return Unit, a message handler has no result" }
                        builder.onMessage(
                            type = packet.messageClass.kotlin as KClass<Message>,
                            handler = messageHandler(controller, method),
                        )
                    }
                }
            }
        }
        return builder.build()
    }

    // True when the handler answers with a CompletableFuture, false when it answers with the response itself.
    private fun returnsFuture(name: String, method: Method, packet: RequestType<*, *>): Boolean {
        if (method.returnType != CompletableFuture::class.java) {
            check(method.returnType == packet.responseClass) {
                "$name must return ${packet.responseClass.name} or a CompletableFuture of it"
            }
            return false
        }
        val future = method.genericReturnType as? ParameterizedType
        check(future?.actualTypeArguments?.singleOrNull() == packet.responseClass) {
            "$name must return CompletableFuture<${packet.responseClass.name}>"
        }
        return true
    }

    private fun requestHandler(controller: Any, method: Method, returnsFuture: Boolean): RequestHandler<Request<Any>, Any> =
        if (method.parameterCount == 1) {
            val function = lambdaOf<Function<Any, Any>>(controller = controller, method = method, samName = "apply", samType = MethodType.genericMethodType(1))
            RequestHandler { request, _ -> futureOf(returnsFuture) { function.apply(request) } }
        } else {
            val function = lambdaOf<BiFunction<Any, Connection, Any>>(controller = controller, method = method, samName = "apply", samType = MethodType.genericMethodType(2))
            RequestHandler { request, connection -> futureOf(returnsFuture) { function.apply(request, connection) } }
        }

    private fun messageHandler(controller: Any, method: Method): MessageHandler<Message> =
        if (method.parameterCount == 1) {
            val consumer = lambdaOf<Consumer<Any>>(
                controller = controller,
                method = method,
                samName = "accept",
                samType = MethodType.genericMethodType(1).changeReturnType(Void.TYPE),
            )
            MessageHandler { message, _ -> consumer.accept(message) }
        } else {
            val consumer = lambdaOf<BiConsumer<Any, Connection>>(
                controller = controller,
                method = method,
                samName = "accept",
                samType = MethodType.genericMethodType(2).changeReturnType(Void.TYPE),
            )
            MessageHandler { message, connection -> consumer.accept(message, connection) }
        }

    // Binds the controller method to a functional interface once, at startup: no Method.invoke on the hot path.
    private inline fun <reified F : Any> lambdaOf(
        controller: Any,
        method: Method,
        samName: String,
        samType: MethodType,
    ): F {
        val implementation = lookup.unreflect(method)
        val site = LambdaMetafactory.metafactory(
            lookup,
            samName,
            MethodType.methodType(F::class.java, controller.javaClass),
            samType,
            implementation,
            implementation.type().dropParameterTypes(0, 1),
        )
        return site.target.invoke(controller) as F
    }

    // A sync result is wrapped in a completed future; a thrown exception becomes a failed future.
    @Suppress("UNCHECKED_CAST")
    private inline fun futureOf(returnsFuture: Boolean, call: () -> Any): CompletableFuture<Any> =
        try {
            val result = call()
            if (returnsFuture) {
                result as CompletableFuture<Any>
            } else {
                CompletableFuture.completedFuture(result)
            }
        } catch (failure: Throwable) {
            CompletableFuture.failedFuture(failure)
        }
}
