"""kaly2's Kotlin libraries, one for each package, and their tests, one target for each size.

A test's size says what it may use, like at Google (https://abseil.io/resources/swe-book/html/ch11.html):
- small: only memory. No database, network, threads or waiting.
- medium: also a database, threads, and other programs on this computer.
- large: also other computers, or an emulator.
"""

load("@rules_kotlin//kotlin:jvm.bzl", "kt_jvm_library", "kt_jvm_test")

NOT_IN_SMALL_TESTS = "Thread.sleep|[^a-zA-Z][tT]hread *[({]|ThreadedHost|ThreadedRunner|CountDownLatch|Executors|PersistentStorage|KalyServer"

def kotlin_files(visibility = ["//core:__subpackages__"]):
    """Lists the Kotlin files in a package and in all the packages below it, for the checks that read them."""
    forgotten = native.glob(["*/**/*Test.kt"], allow_empty = True)
    if forgotten:
        fail("These tests don't run until their folder has a BUILD.bazel: " + ", ".join(forgotten))
    native.filegroup(
        name = "kotlin_files",
        srcs = native.glob(["**/*.kt"], allow_empty = True) + [
            "//%s/%s:kotlin_files" % (native.package_name(), package)
            for package in native.subpackages(include = ["**"], allow_empty = True)
        ],
        visibility = visibility,
    )

def kotlin_library(name, **kwargs):
    """All the Kotlin files in a package, and in the folders below it that have no BUILD.bazel."""
    kotlin_files()
    kt_jvm_library(
        name = name,
        srcs = native.glob(["**/*.kt"]),
        visibility = ["//:__subpackages__"],
        **kwargs
    )

def kotlin_tests(size, srcs, deps, shard_count = None):
    """Runs a package's tests of one size, e.g. bazel test //.../slam:small --test_filter=FastSLAMTest"""
    if not native.existing_rule("kotlin_files"):
        kotlin_files()
    package = native.package_name().split("src/test/kotlin/")[1].replace("/", ".")
    suite = size.capitalize() + "Tests"
    check = ""
    if size == "small":
        check = "if grep -nE '%s' $(SRCS) >&2; then echo 'Small tests may not use these, see tools/kotlin.bzl' >&2; exit 1; fi; " % NOT_IN_SMALL_TESTS

    # Lists every test class, so a new one can't be forgotten
    native.genrule(
        name = size + "_suite",
        testonly = True,
        srcs = srcs,
        outs = [suite + ".kt"],
        cmd = check + "echo '%s' > $@" % """
            package {package}

            @org.junit.runner.RunWith(org.junit.runners.Suite::class)
            @org.junit.runners.Suite.SuiteClasses({classes})
            class {suite}
        """.format(
            classes = ", ".join([src.removesuffix(".kt") + "::class" for src in srcs]),
            package = package,
            suite = suite,
        ),
    )
    kt_jvm_test(
        name = size,
        size = size,
        srcs = srcs + [":" + size + "_suite"],
        kotlinc_opts = "//tools:test_options",
        shard_count = shard_count,
        tags = ["block-network"] if size == "small" else [],
        test_class = package + "." + suite,
        # Small tests can't open a database, because they don't get its drivers
        runtime_deps = ["@rules_kotlin//kotlin/compiler:kotlin-reflect"] + ([] if size == "small" else ["//core:database_drivers"]),
        deps = deps + [
            "//core:ev3classes",
            "//core/src/test/kotlin/ca/joelathiessen/kaly2/core/tests/pc/unit/util:test_util",
            "@maven//:junit_junit",
            "@maven//:org_mockito_kotlin_mockito_kotlin",
            "@maven//:org_mockito_mockito_core",
        ],
    )
