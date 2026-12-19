Import("env")
# Arduino ESP32 4.0.0 forwards --Map and its filename as separate driver
# arguments. Pass one relative linker argument to avoid dumping the map to stdout.
flags = env["LINKFLAGS"]
if "-Wl,--Map" in flags:
    index = flags.index("-Wl,--Map")
    flags[index : index + 2] = ["-Wl,-Map=.pio/build/esp32/firmware.map"]
