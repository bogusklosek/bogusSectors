package dev.klosek.sectors.api;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

/**
 * Turns values into bytes and back, for {@link PlayerDataKey}, {@link ArrivalAction} and {@link SectorChannel}. Bytes
 * written by an older version of your plugin may reach a sector running a newer one, so keep the format readable across
 * versions.
 */
public interface DataCodec<T> {

    DataCodec<String> STRING = of(
            value -> value.getBytes(StandardCharsets.UTF_8),
            bytes -> new String(bytes, StandardCharsets.UTF_8));

    DataCodec<Integer> INT = of(
            value -> ByteBuffer.allocate(Integer.BYTES).putInt(value).array(),
            bytes -> ByteBuffer.wrap(bytes).getInt());

    byte[] encode(T value);

    T decode(byte[] bytes);

    static <T> DataCodec<T> of(Function<T, byte[]> encoder, Function<byte[], T> decoder) {
        return new DataCodec<>() {
            @Override
            public byte[] encode(T value) {
                return encoder.apply(value);
            }

            @Override
            public T decode(byte[] bytes) {
                return decoder.apply(bytes);
            }
        };
    }
}
