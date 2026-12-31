package com.kbi.gateway.domain;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.HexFormat;

/** What counts as one client: an IPv4 address, or the /64 network of an IPv6 address. */
public final class ClientKey {
  private ClientKey() {}

  /**
   * The key of the address of a connection.
   *
   * @param address a literal address, as the server reports it; no name is looked up
   */
  public static String of(String address) {
    try {
      InetAddress parsed = InetAddress.getByName(address);
      if (parsed instanceof Inet6Address) {
        // One client controls all addresses of its /64 network.
        return HexFormat.of().formatHex(Arrays.copyOf(parsed.getAddress(), 8)) + "/64";
      }
      return parsed.getHostAddress();
    } catch (UnknownHostException invalid) {
      throw new IllegalArgumentException("not an address", invalid);
    }
  }
}
