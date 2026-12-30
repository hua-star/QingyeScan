package io.qingye.scan;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.swing.*;

// JDK 17 jpackage derives the MSI ProductCode from vendor, application name and version.
// Only target our own registered product. Windows Installer owns removal and its confirmation UI.
final class Installation {
  static final String VERSION = "1.4.0";
  static final String NAME = System.getProperty("qingye.product", "Qingye");

  static String code() {
    String key = "ProductCode/Qingye/" + NAME + "/" + VERSION;
    return "{"
        + UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8))
            .toString()
            .toUpperCase(Locale.ROOT)
        + "}";
  }

  static String binary(String name) {
    return Path.of(System.getenv("SystemRoot"), "System32", name + ".exe").toString();
  }

  static boolean installed() throws Exception {
    if (!Desktop.WINDOWS) return false;
    if (!List.of("Qingye", "QingyeSetupTest").contains(NAME)) return false;
    for (String hive : List.of("HKCU", "HKLM")) {
      String path = hive + "\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\" + code();
      Process p =
          new ProcessBuilder(binary("reg"), "query", path, "/v", "DisplayVersion", "/reg:64")
              .redirectError(ProcessBuilder.Redirect.DISCARD)
              .start();
      String result = new String(p.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
      if (p.waitFor() == 0 && result.strip().endsWith(" " + VERSION)) return true;
    }
    return false;
  }

  static ProcessBuilder removal() throws Exception {
    if (!installed()) throw new IOException("未检测到本版本的安装记录，请在 Windows 设置的“已安装的应用”中检查。");
    return new ProcessBuilder(binary("msiexec"), "/x", code());
  }

  static void ask(Desktop app) {
    if (app.busy) return;
    try {
      ProcessBuilder command = removal();
      if (JOptionPane.showConfirmDialog(
              app.frame,
              "将退出青页扫描并打开 Windows 卸载向导。\n未导出的页面会丢失。已经另存的文件会保留。\n请先保存工作区，确定继续吗？",
              "卸载青页扫描",
              JOptionPane.YES_NO_OPTION,
              JOptionPane.WARNING_MESSAGE)
          != 0) return;
      command.directory(Path.of(System.getProperty("java.io.tmpdir")).toFile()).start();
      app.frame.dispose();
      System.exit(0);
    } catch (Exception ex) {
      app.message(ex.getMessage());
    }
  }
}
