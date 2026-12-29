package ca.joelathiessen.kaly2.android

import ca.joelathiessen.kaly2.android.repository.LocalRobotSessionApiServiceTest
import ca.joelathiessen.kaly2.android.repository.RobotSessionRepositoryTest
import ca.joelathiessen.kaly2.android.ui.main.MainActivityPresenterTest
import ca.joelathiessen.kaly2.android.ui.main.MainActivityTest
import ca.joelathiessen.kaly2.android.ui.main.RobotOnScreenTest
import org.junit.runner.RunWith
import org.junit.runners.Suite

/** Every Android test. They share one Bazel target, because each target builds a 270 MB file. */
@RunWith(Suite::class)
@Suite.SuiteClasses(
    AndroidImageTest::class,
    BluetoothSerialConnectionTest::class,
    LocalRobotSessionApiServiceTest::class,
    MainActivityPresenterTest::class,
    MainActivityTest::class,
    RobotOnScreenTest::class,
    RobotSessionRepositoryTest::class
)
class AllTests
