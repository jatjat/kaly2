Seed all randomness, so every run is the same: both tests and app code, no exceptions.

You're free to change tests when you optimize, as long as they maintain their representativeness and their correctness for their acceptance criteria.

In CI, zero-change builds must not take over a minute. On average, a build with any change shouldn't take over a minute either, if GitHub's caches are present.

Only a human may raise CI's time limits.
