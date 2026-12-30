package io.qingye.scan;

import java.nio.file.*;
import java.util.*;

// Only the disposable test profile may be removed without an interactive Windows prompt.
public class UninstallTest {
  public static void main(String[] args) throws Exception {
    if (!"QingyeSetupTest".equals(Installation.NAME)
        || !Installation.code().equals("{4A90AE88-0213-3764-9036-B021916BA24A}"))
      throw new AssertionError("Test profile mismatch");
    var p = Installation.removal();
    System.out.println(p.command());
    if (!p.command().subList(1, 3).equals(List.of("/x", Installation.code())))
      throw new AssertionError("Wrong product");
    p.command()
        .addAll(
            List.of(
                "/qn",
                "/norestart",
                "/l*v",
                Path.of("build/uninstall-test.log").toAbsolutePath().toString()));
    if (p.start().waitFor() != 0 || Installation.installed())
      throw new AssertionError("Test profile still registered");
    System.out.println("PASS in-app uninstall command and Windows registration cleanup");
  }
}
