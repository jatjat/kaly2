"""A fake EV3 and distance sensor, over the Android emulator's Bluetooth.

The test asks for things over a plain text port, one word per connection:
on, off, or sent (the types of the commands the app has sent so far).
"""

import asyncio
import json
import sys
import time

from bumble.core import UUID
from bumble.device import Device, DeviceConfiguration
from bumble.hci import Address
from bumble.pairing import PairingConfig, PairingDelegate
from bumble.rfcomm import DLC, Server, make_service_sdp_records
from bumble.transport import open_transport

SERIAL_PORT = UUID("00001101-0000-1000-8000-00805F9B34FB")
SERVICE_RECORD = 0x00010001
CONTROL_PORT = 8123
# The app looks every 10 ms if the sensor is turning
SENSOR_TURN_SECONDS = 0.1


class PinDelegate(PairingDelegate):
    def __init__(self) -> None:
        # Otherwise Bumble refuses to give a PIN
        super().__init__(PairingDelegate.IoCapability.KEYBOARD_INPUT_ONLY)

    async def get_string(self, max_length: int) -> str:
        return "1234"


class SerialDevice:
    def __init__(self, name: str, address: str):
        self.name = name
        self.address = address

    def next_line(self) -> str:
        raise NotImplementedError

    def on_line(self, line: str) -> None:
        pass

    async def start(self, transport_name: str) -> None:
        self.transport = await open_transport(f"{transport_name}:name={self.name}")
        config = DeviceConfiguration(
            name=self.name,
            address=Address(self.address, Address.PUBLIC_DEVICE_ADDRESS),
            le_enabled=False,
            classic_enabled=True,
            # The real ones ask for a PIN
            classic_ssp_enabled=False,
            # Phones can't find this device until switch_on
            discoverable=False,
            connectable=False,
        )
        self.device = Device.from_config_with_hci(config, self.transport.source, self.transport.sink)
        self.device.pairing_config_factory = lambda connection: PairingConfig(delegate=PinDelegate())
        channel = Server(self.device).listen(self.on_connected)
        self.device.sdp_service_records = {SERVICE_RECORD: make_service_sdp_records(SERVICE_RECORD, channel, SERIAL_PORT)}
        await self.device.power_on()

    async def switch_on(self) -> None:
        await self.device.set_discoverable(True)
        await self.device.set_connectable(True)
        print(f"{self.name} is on", flush=True)

    async def switch_off(self) -> None:
        await self.device.set_discoverable(False)
        await self.device.set_connectable(False)
        for connection in list(self.device.connections.values()):
            await connection.disconnect()
        print(f"{self.name} is off", flush=True)

    def on_connected(self, link: DLC) -> None:
        print(f"{self.name}: the app connected", flush=True)
        received = bytearray()

        def on_data(data: bytes) -> None:
            received.extend(data)
            while b"\n" in received:
                line, _, rest = bytes(received).partition(b"\n")
                received[:] = rest
                self.on_line(line.decode())

        link.sink = on_data
        sending = asyncio.create_task(self.keep_sending(link))
        link.on(link.EVENT_CLOSE, sending.cancel)

    async def keep_sending(self, link: DLC) -> None:
        while link.state == DLC.State.CONNECTED:
            link.write(self.next_line() + "\n")
            # Waits until the phone has room for more, so this sends as fast as the app reads
            await link.drain()


class Ev3(SerialDevice):
    def __init__(self) -> None:
        super().__init__("EV3", "00:16:53:00:00:01")
        self.sent: set[str] = set()
        self.steer_angle = 0.0
        self.travel_speed = 0.0
        self.travel_angle = 0.0
        self.turning_until = 0.0
        self.last_time = time.monotonic()

    async def switch_off(self) -> None:
        # A robot that's off doesn't drive, so it's in the same place when it's switched on again
        self.travel_speed = 0.0
        await super().switch_off()

    def next_line(self) -> str:
        now = time.monotonic()
        self.travel_angle += self.travel_speed * (now - self.last_time)
        self.last_time = now
        left = self.turning_until - now
        return json.dumps({
            "steerAngle": self.steer_angle,
            "sensorAngle": max(left, 0.0) / SENSOR_TURN_SECONDS * 6.2,
            "sensorSpinning": left > 0,
            "travelAngle": self.travel_angle,
            "travelSpeed": self.travel_speed,
        })

    def on_line(self, line: str) -> None:
        command = json.loads(line)
        self.sent.add(command["type"])
        if command["type"] == "RobotSpinner":
            self.turning_until = time.monotonic() + SENSOR_TURN_SECONDS
        elif command["type"] == "RobotPilot":
            self.steer_angle = command["steerAngle"]
            self.travel_speed = command["travelSpeed"]


class DistanceSensor(SerialDevice):
    def __init__(self) -> None:
        super().__init__("HC05", "00:16:53:00:00:02")

    def next_line(self) -> str:
        return "150.0"


async def main(transport_name: str) -> None:
    ev3 = Ev3()
    sensor = DistanceSensor()
    devices = [ev3, sensor]
    for device in devices:
        await device.start(transport_name)

    # Android finds devices in a random order. Switch the sensor on once the phone has found the
    # EV3, so that every run pairs with them in the same order
    found = asyncio.Event()
    ev3.device.once(ev3.device.EVENT_CONNECTION, lambda connection: found.set())

    async def switch_sensor_on() -> None:
        await found.wait()
        await sensor.switch_on()

    switching_on = asyncio.create_task(switch_sensor_on())
    await ev3.switch_on()

    async def on_request(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        word = (await reader.readline()).decode().strip()
        for device in devices:
            if word == "on":
                await device.switch_on()
            elif word == "off":
                await device.switch_off()
        writer.write((" ".join(sorted(ev3.sent)) + "\n").encode())
        await writer.drain()
        writer.close()

    server = await asyncio.start_server(on_request, "127.0.0.1", CONTROL_PORT)
    print("ready", flush=True)
    await server.serve_forever()


if __name__ == "__main__":
    asyncio.run(main(sys.argv[1] if len(sys.argv) > 1 else "android-netsim"))
