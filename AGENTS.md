Seed all randomness, so every run is the same: both tests and app code, no exceptions.

You're free to change tests when you optimize, as long as they maintain their representativeness and their correctness for their acceptance criteria.

Don't sleep in tests: wait for the specific event, instead of a predefined number of seconds.

Name robots, sensors and the like by what they are: `Real` for real hardware and `Sim` for simulated ones, both for production, and `Fake` for our own stand-ins in tests. Only call something a mock if Mockito makes it. Fakes run at full speed and never sleep.

In CI, zero-change builds must not take over a minute. On average, a build with any change shouldn't take over a minute either, if GitHub's caches are present.

Only a human may raise CI's time limits.

Follow Google's conventions for Bazel, like a `BUILD.bazel` in each folder and standard rules instead of our own: https://bazel.build/build/style-guide

Never delete Bazel's outputs or caches with `rm -rf`: that can break Bazel. Remove a checkout's outputs with `bazel clean`, and let Bazel trim a disk cache itself, with `--experimental_disk_cache_gc_max_size`.
