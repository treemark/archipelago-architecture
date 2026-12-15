package com.archipelago.core.pulumi.environment;

/**
 * An immutable IPv4 CIDR block. Parses `a.b.c.d/prefix` and answers the
 * containment/overlap questions the slice validator (§5.7.2) needs. Host bits
 * are zeroed on parse, so `10.42.1.7/20` and `10.42.0.0/20` are equal.
 */
public final class Cidr {

    private final int prefix;
    private final long network; // 32-bit, host bits zeroed

    private Cidr(int prefix, long network) {
        this.prefix = prefix;
        this.network = network;
    }

    public static Cidr parse(String cidr) {
        if (cidr == null) {
            throw new IllegalArgumentException("cidr must not be null");
        }
        int slash = cidr.lastIndexOf('/');
        if (slash <= 0 || slash == cidr.length() - 1) {
            throw new IllegalArgumentException("invalid CIDR: " + cidr);
        }
        long ip = parseIp(cidr.substring(0, slash));
        int prefix;
        try {
            prefix = Integer.parseInt(cidr.substring(slash + 1));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid CIDR prefix: " + cidr, e);
        }
        if (prefix < 0 || prefix > 32) {
            throw new IllegalArgumentException("CIDR prefix out of range 0..32: " + cidr);
        }
        long mask = prefix == 0 ? 0L : (0xFFFFFFFFL << (32 - prefix));
        return new Cidr(prefix, ip & mask);
    }

    private static long parseIp(String dotted) {
        String[] parts = dotted.split("\\.", -1);
        if (parts.length != 4) {
            throw new IllegalArgumentException("invalid IPv4: " + dotted);
        }
        long ip = 0;
        for (String part : parts) {
            int octet;
            try {
                octet = Integer.parseInt(part);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("invalid IPv4: " + dotted, e);
            }
            if (octet < 0 || octet > 255) {
                throw new IllegalArgumentException("invalid IPv4: " + dotted);
            }
            ip = (ip << 8) | octet;
        }
        return ip;
    }

    public int prefixLength() {
        return prefix;
    }

    public long networkAddress() {
        return network;
    }

    public long broadcastAddress() {
        if (prefix == 32) {
            return network;
        }
        return network | ((1L << (32 - prefix)) - 1);
    }

    public long addressCount() {
        return 1L << (32 - prefix);
    }

    /** True when {@code other} lies entirely within this block. */
    public boolean contains(Cidr other) {
        return prefix <= other.prefix
                && network <= other.network
                && other.broadcastAddress() <= broadcastAddress();
    }

    /** True when this block and {@code other} share at least one address. */
    public boolean overlaps(Cidr other) {
        return network <= other.broadcastAddress() && other.network <= broadcastAddress();
    }

    /** The {@code index}-th sub-block of {@code newPrefix} length inside this block. */
    public Cidr subnet(int newPrefix, int index) {
        if (newPrefix < prefix || newPrefix > 32) {
            throw new IllegalArgumentException("subnet prefix out of range: /" + newPrefix);
        }
        long size = 1L << (32 - newPrefix);
        long base = network + (long) index * size;
        if (base > broadcastAddress()) {
            throw new IllegalArgumentException("subnet index out of range: " + index);
        }
        return new Cidr(newPrefix, base);
    }

    @Override
    public String toString() {
        return ((network >>> 24) & 0xFF) + "." + ((network >>> 16) & 0xFF) + "."
                + ((network >>> 8) & 0xFF) + "." + (network & 0xFF) + "/" + prefix;
    }
}
