#include "LeakTrack.h"
#include "TrustAnchors.h"
#include <Arduino.h>
#include <HTTPClient.h>
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <atomic>
#include <esp_app_desc.h>
#include <esp_arduino_version.h>
#include <esp_heap_caps.h>
#include <esp_system.h>
#include <esp_timer.h>
#include <new>
#include <sys/time.h>

namespace
{
constexpr int ContactPin = 27;
constexpr int HumidityPin = 34;
constexpr int LevelPin = 35;
constexpr int FlowPin = 25;
constexpr int GreenPin = 18;
constexpr int RedPin = 19;
constexpr int TestPin = 26;
constexpr uint64_t ReconnectIntervalMs = 10000;
constexpr uint64_t ButtonLockoutMs = 50;
constexpr uint64_t FaultBlinkHalfPeriodMs = 150;
constexpr uint64_t NetworkBlinkHalfPeriodMs = 500;
constexpr size_t MinimumCaPemBytes = 200;
constexpr size_t MaximumCaPemBytes = 16384;
constexpr size_t MaximumSerialLineBytes = 512;
constexpr int SerialCharactersPerLoop = 64;
constexpr uint32_t NetworkTaskStackBytes = 16384;
// Equal priority permits tick time-slicing with IDLE0 during CPU-bound TLS work.
static_assert(configUSE_PREEMPTION == 1 && configUSE_TIME_SLICING == 1,
              "HTTPS requires preemption and equal-priority time slicing");
constexpr UBaseType_t NetworkTaskPriority = tskIDLE_PRIORITY;
constexpr BaseType_t NetworkTaskCore = 0;
constexpr uint32_t DiagnosticsPeriodMs = 1000;
TaskHandle_t networkTask = nullptr;

struct NetworkMetrics
{
    std::atomic<uint32_t> phase{0};
    std::atomic<uint32_t> phaseStarted{0};
    std::atomic<int> rawHttp{0};
    std::atomic<int> http{0};
    std::atomic<int> tls{0};
    std::atomic<bool> allocationFailure{false};
} networkMetrics;

portMUX_TYPE pulseMutex = portMUX_INITIALIZER_UNLOCKED;
volatile uint32_t pulses = 0;
std::mutex trustMutex;
std::string trust = TrustAnchors;
std::string trustInput;
std::string line;
bool receivingTrust = false;
bool lineOverflow = false;
uint64_t lastSample = 0;
uint64_t lastReconnect = 0;

uint64_t monotonic()
{
    return static_cast<uint64_t>(esp_timer_get_time() / 1000);
}

void IRAM_ATTR pulse()
{
    portENTER_CRITICAL_ISR(&pulseMutex);
    pulses = pulses + 1;
    portEXIT_CRITICAL_ISR(&pulseMutex);
}

leaktrack::Engine &monitoring()
{
    static leaktrack::Engine instance(
        []
        {
            char boot[33];
            snprintf(boot, sizeof(boot), "%08lx%08lx%08lx%08lx", static_cast<unsigned long>(esp_random()),
                     static_cast<unsigned long>(esp_random()), static_cast<unsigned long>(esp_random()),
                     static_cast<unsigned long>(esp_random()));
            return std::string(boot);
        }());
    return instance;
}

// Only the Arduino loop/setup task writes Serial; HTTPS diagnostics use atomic snapshots.
void say(const std::string &value)
{
    Serial.println(value.c_str());
}

void setNetworkPhase(uint32_t phase)
{
    networkMetrics.phaseStarted = millis();
    networkMetrics.phase = phase;
}

void reportNetwork()
{
    static uint32_t previous = 0;
    static bool memoryLine = false;
    const uint32_t now = millis();
    if (now - previous < DiagnosticsPeriodMs)
    {
        return;
    }
    char text[160];
    int length;
    if (memoryLine)
    {
        length = snprintf(
            text, sizeof(text), "net heap=%lu min_heap=%lu largest=%lu stack_free=%lu\n",
            static_cast<unsigned long>(esp_get_free_heap_size()),
            static_cast<unsigned long>(esp_get_minimum_free_heap_size()),
            static_cast<unsigned long>(heap_caps_get_largest_free_block(MALLOC_CAP_8BIT)),
            static_cast<unsigned long>((networkTask ? uxTaskGetStackHighWaterMark(networkTask) : 0)));
    }
    else
    {
        length = snprintf(text, sizeof(text),
                          "net phase=%lu age_ms=%lu wifi=%u http=%d transport=%d tls=%d oom=%u\n",
                          static_cast<unsigned long>(networkMetrics.phase.load()),
                          static_cast<unsigned long>(now - networkMetrics.phaseStarted.load()),
                          WiFi.status() == WL_CONNECTED ? 1U : 0U, networkMetrics.http.load(),
                          networkMetrics.rawHttp.load(), networkMetrics.tls.load(),
                          networkMetrics.allocationFailure.load() ? 1U : 0U);
    }
    // Do not block sampling on a full Serial buffer.
    if (length > 0 && length < static_cast<int>(sizeof(text)) && Serial.availableForWrite() >= length)
    {
        Serial.write(reinterpret_cast<const uint8_t *>(text), static_cast<size_t>(length));
        previous = now;
        memoryLine = !memoryLine;
    }
}

int submit(const leaktrack::Work &work)
{
    std::string anchors;
    {
        std::lock_guard<std::mutex> lock(trustMutex);
        anchors = trust;
    }
    setNetworkPhase(1);
    WiFiClientSecure client;
    client.setCACert(anchors.c_str());
    client.setHandshakeTimeout(leaktrack::NetworkTimeoutMs / 1000);
    HTTPClient http;
    http.setConnectTimeout(leaktrack::NetworkTimeoutMs);
    http.setTimeout(leaktrack::NetworkTimeoutMs);
    http.setFollowRedirects(HTTPC_DISABLE_FOLLOW_REDIRECTS);
    int status = 0;
    const std::string url = work.api + "/api/v1/iot/devices/" + work.device + "/readings";
    if (http.begin(client, url.c_str()))
    {
        http.addHeader("Content-Type", "application/json");
        http.addHeader("X-Device-Key", work.key.c_str());
        setNetworkPhase(2);
        status = http.POST(reinterpret_cast<uint8_t *>(const_cast<char *>(work.payload.data())),
                           work.payload.size());
        networkMetrics.rawHttp = status;
        char tlsText[96];
        networkMetrics.tls = client.lastError(tlsText, sizeof(tlsText));
        http.end();
    }

    return status > 0 ? status : 0;
}

void sender(void *)
{
    for (;;)
    {
        uint32_t delayMs = leaktrack::SenderPollMs;
        bool allocationFailed = false;
        if (WiFi.status() == WL_CONNECTED)
        {
            std::optional<leaktrack::Work> work;
            int status = 0;
            try
            {
                work = monitoring().take(monotonic());
                if (work)
                {
                    networkMetrics.rawHttp = 0;
                    networkMetrics.tls = 0;
                    networkMetrics.allocationFailure = false;
                    status = submit(*work);
                }
            }
            catch (const std::bad_alloc &)
            {
                allocationFailed = true;
                networkMetrics.allocationFailure = true;
                networkMetrics.rawHttp = HTTPC_ERROR_TOO_LESS_RAM;
                delayMs = 1000;
            }
            if (work)
            {
                monitoring().finish(work->id, status, monotonic());
                networkMetrics.http = status;
            }
            if (work || allocationFailed)
            {
                setNetworkPhase(0);
            }
        }
        else
        {
            monitoring().link(false);
        }
        vTaskDelay(pdMS_TO_TICKS(delayMs));
    }
}

void command(const std::string &value)
{
    if (value == "trust begin")
    {
        receivingTrust = true;
        trustInput.clear();
        say("PEM input / PEM: trust end");
        return;
    }
    if (receivingTrust)
    {
        if (value == "trust end")
        {
            receivingTrust = false;
            if (trustInput.size() < MinimumCaPemBytes ||
                trustInput.find("-----BEGIN CERTIFICATE-----") == std::string::npos ||
                trustInput.find("-----END CERTIFICATE-----") == std::string::npos ||
                trustInput.find("PRIVATE KEY") != std::string::npos)
            {
                trustInput.clear();
                say(monitoring().config().ukrainian ? "Неправильний CA PEM." : "Invalid CA PEM.");
                return;
            }
            {
                std::lock_guard<std::mutex> lock(trustMutex);
                trust = trustInput;
            }
            trustInput.clear();
            say("CA PEM OK");
            return;
        }
        if (trustInput.size() + value.size() + 1 > MaximumCaPemBytes)
        {
            receivingTrust = false;
            trustInput.clear();
            say("PEM limit");
            return;
        }
        trustInput += value + "\n";
        return;
    }
    say(monitoring().command(value));
}

void synchronizeClock(uint64_t now)
{
    timeval tv{};
    gettimeofday(&tv, nullptr);
    if (tv.tv_sec >= leaktrack::MinimumUtcMs / 1000)
    {
        monitoring().synchronize(now, static_cast<int64_t>(tv.tv_sec) * 1000 + tv.tv_usec / 1000);
    }
}

void sampleSensors(uint64_t now, const leaktrack::Config &config)
{
    if (now - lastSample >= config.sampleMs)
    {
        leaktrack::Raw raw;
        raw.contact = digitalRead(ContactPin) == LOW;
        raw.humidity = analogRead(HumidityPin);
        raw.level = analogRead(LevelPin);
        portENTER_CRITICAL(&pulseMutex);
        raw.pulses = pulses;
        pulses = 0;
        portEXIT_CRITICAL(&pulseMutex);
        uint64_t elapsed = now - lastSample;
        lastSample = now;
        if (monitoring().sample(raw, elapsed, now))
        {
            say(monitoring().latestLog());
            say(monitoring().command("status"));
        }
    }
}

void checkDiagnosticsButton(uint64_t now)
{
    static bool pressed = false;
    static uint64_t changed = 0;
    bool current = digitalRead(TestPin) == LOW;
    if (current != pressed && now - changed >= ButtonLockoutMs)
    {
        pressed = current;
        changed = now;
        if (pressed)
        {
            say(monitoring().selftest());
        }
    }
}

void updateIndicators(uint64_t now)
{
    auto state = monitoring().state();
    bool green = false;
    bool red = false;
    if (state.emergency)
    {
        red = true;
    }
    else if (state.fault || state.paused || !state.clockReady)
    {
        red = (now / FaultBlinkHalfPeriodMs) % 2;
    }
    else if (state.networkUnavailable)
    {
        green = (now / NetworkBlinkHalfPeriodMs) % 2;
        red = !green;
    }
    else
    {
        green = true;
    }
    digitalWrite(GreenPin, green);
    digitalWrite(RedPin, red);
}

void readSerialCommands()
{
    // Bound serial work so incoming configuration cannot starve acquisition.
    for (int count = 0; count < SerialCharactersPerLoop && Serial.available(); ++count)
    {
        char c = static_cast<char>(Serial.read());
        if (c == '\n')
        {
            if (!lineOverflow)
            {
                command(line);
            }
            else
            {
                say("Input limit / Ліміт "
                    "введення");
            }
            lineOverflow = false;
            std::fill(line.begin(), line.end(), '\0');
            line.clear();
        }
        else if (c != '\r')
        {
            if (!lineOverflow && line.size() < MaximumSerialLineBytes)
            {
                line += c;
            }
            else
            {
                lineOverflow = true;
                line.clear();
            }
        }
    }
}
}

void setup()
{
    Serial.begin(115200);
    pinMode(ContactPin, INPUT_PULLUP);
    pinMode(TestPin, INPUT_PULLUP);
    pinMode(GreenPin, OUTPUT);
    pinMode(RedPin, OUTPUT);
    pinMode(FlowPin, INPUT);
    analogReadResolution(12);
    // Match the first elapsed interval to the start of pulse acquisition.
    lastSample = monotonic();
    attachInterrupt(digitalPinToInterrupt(FlowPin), pulse, RISING);
    WiFi.mode(WIFI_STA);
    WiFi.begin("Wokwi-GUEST", "", 6);
    // Complete construction before publishing any task that can access the engine.
    (void)monitoring();
    const esp_app_desc_t *description = esp_app_get_description();
    char digest[65] = {};
    if (description)
    {
        for (size_t i = 0; i < 32; ++i)
        {
            snprintf(digest + 2 * i, 3, "%02x", static_cast<unsigned>(description->app_elf_sha256[i]));
        }
    }
    Serial.printf("Firmware Arduino=%u.%u.%u IDF=%s elf=%s\n", ESP_ARDUINO_VERSION_MAJOR,
                  ESP_ARDUINO_VERSION_MINOR, ESP_ARDUINO_VERSION_PATCH, esp_get_idf_version(), digest);
    Serial.printf("HTTPS core=%d priority=%u stack_bytes=%lu preempt=%d timeslice=%d\n",
                  static_cast<int>(NetworkTaskCore), static_cast<unsigned>(NetworkTaskPriority),
                  static_cast<unsigned long>(NetworkTaskStackBytes), configUSE_PREEMPTION,
                  configUSE_TIME_SLICING);
    configTime(0, 0, "pool.ntp.org", "time.google.com");
    BaseType_t created = xTaskCreatePinnedToCore(sender, "https", NetworkTaskStackBytes, nullptr,
                                                 NetworkTaskPriority, &networkTask, NetworkTaskCore);
    if (created != pdPASS)
    {
        monitoring().loggingHealthy(false);
        say("Network worker failure");
    }
    say("LeakTrack: help | status | selftest | lang en|uk | network off|on | set <setting> <value>. No "
        "secret echo.");
}

void loop()
{
    const uint64_t now = monotonic();
    synchronizeClock(now);
    auto config = monitoring().config();
    if (config.network && WiFi.status() != WL_CONNECTED && now - lastReconnect > ReconnectIntervalMs)
    {
        lastReconnect = now;
        WiFi.reconnect();
    }
    sampleSensors(now, config);
    checkDiagnosticsButton(now);
    updateIndicators(now);
    readSerialCommands();
    reportNetwork();
    delay(1);
}
