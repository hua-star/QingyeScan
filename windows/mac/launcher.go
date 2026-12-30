// Native Finder entry point. Replaces itself with the bundled JVM, independent of PATH.
package main

import (
	"fmt"
	"os"
	"path/filepath"
	"syscall"
)

func main() {
	exe, err := os.Executable()
	if err != nil {
		panic(err)
	}
	dir := filepath.Join(filepath.Dir(exe), "..", "Resources")
	java := filepath.Join(dir, "runtime", "Contents", "Home", "bin", "java")
	args := []string{java, "-Xmx1400m", "-Dfile.encoding=UTF-8", "-Dapple.awt.application.name=青页扫描", "-Xdock:name=青页扫描", "-Xdock:icon=" + filepath.Join(dir, "logo.icns"), "-cp", filepath.Join(dir, "app", "*"), "io.qingye.scan.Desktop"}
	// Do not forward Finder arguments to the application's diagnostic mode.
	if err = syscall.Exec(java, args, os.Environ()); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}
