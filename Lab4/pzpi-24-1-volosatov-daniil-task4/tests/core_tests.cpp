#include "LeakTrack.h"
#include <functional>
#include <future>
#include <iostream>
#include <limits>
#include <stdexcept>
using namespace leaktrack;

namespace
{
int passed = 0;
int failed = 0;

void check(bool value)
{
    if (!value)
    {
        throw std::runtime_error("assertion failed");
    }
}

void close(double actual, double expected)
{
    check(std::fabs(actual - expected) < 0.001);
}

void test(const char *name, const std::function<void()> &run)
{
    try
    {
        run();
        ++passed;
        std::cout << "PASS " << name << '\n';
    }
    catch (const std::exception &e)
    {
        ++failed;
        std::cerr << "FAIL " << name << ": " << e.what() << '\n';
    }
}

Config ready()
{
    Config c;
    c.device = "11111111-2222-4333-8444-555555555555";
    c.key = std::string(40, 'x');
    c.api = "https://localhost:8443";
    return c;
}

void prepare(Engine &e)
{
    check(e.configure(ready()));
    e.synchronize(0, 1767225600000LL);
}

void sample(Engine &e, uint64_t t)
{
    check(e.sample(Raw{}, 100, t));
}
}

int main()
{
    test("configuration defaults",
         []
         {
             Config c;
             check(c.valid());
             check(!c.provisioned());
             check(c.publishMs == 5000);
             check(Capacity == 100);
         });
    test("configuration rejects credentials and HTTP",
         []
         {
             auto c = ready();
             c.api = "http://localhost";
             check(!c.valid());
             c = ready();
             c.key = "short";
             check(!c.valid());
             c = ready();
             c.key = std::string(40, 'x') + "\r";
             check(!c.valid());
         });
    test("origin validation",
         []
         {
             check(httpsOrigin("https://example.test:443"));
             check(!httpsOrigin("https://example.test/"));
             check(!httpsOrigin("https://a@b"));
             check(!httpsOrigin("https://a:0"));
             check(!httpsOrigin("https://a:99999"));
         });
    test("numeric configuration limits",
         []
         {
             auto c = ready();
             c.window = 0;
             check(!c.valid());
             c = ready();
             c.sampleMs = 0;
             check(!c.valid());
             c = ready();
             c.levelScale = std::nan("");
             check(!c.valid());
         });
    test("ADC conversion and flow formula",
         []
         {
             Processor p;
             Config c;
             c.window = 1;
             Raw r;
             r.humidity = 4095;
             r.level = 2048;
             r.pulses = 450;
             auto v = p.process(r, 1000, 1000, c);
             check(bool(v));
             close(v->humidity, 100);
             close(v->level, 100.0 * 2048 / 4095);
             close(v->flow, 60);
         });
    test("moving average",
         []
         {
             Processor p;
             Config c;
             c.window = 2;
             Raw r;
             r.humidity = 0;
             p.process(r, 100, 100, c);
             r.humidity = 4095;
             auto v = p.process(r, 100, 200, c);
             close(v->humidity, 50);
             v = p.process(r, 100, 300, c);
             close(v->humidity, 100);
         });
    test("invalid measurements",
         []
         {
             Processor p;
             Config c;
             Raw r;
             r.humidity = -1;
             check(!p.process(r, 100, 100, c));
             r.humidity = 0;
             r.level = 4096;
             check(!p.process(r, 100, 100, c));
             r.level = 0;
             check(!p.process(r, 0, 100, c));
         });
    test("contact debounce",
         []
         {
             Processor p;
             Config c;
             Raw r;
             r.contact = true;
             check(!p.process(r, 100, 100, c)->contact);
             check(!p.process(r, 10, 110, c)->contact);
             check(p.process(r, 20, 130, c)->contact);
         });
    test("all alarm indicators and boundaries",
         []
         {
             Config c;
             Values v;
             check(!emergency(v, c));
             v.humidity = 80;
             check(emergency(v, c));
             v = {};
             v.level = 10;
             check(emergency(v, c));
             v = {};
             v.flow = 5;
             check(emergency(v, c));
             v = {};
             v.contact = true;
             check(emergency(v, c));
         });
    test("five second event cadence",
         []
         {
             Engine e("boot");
             prepare(e);
             check(!e.sample(Raw{}, 100, 4999));
             sample(e, 5000);
             check(e.state().pending == 1);
             check(!e.sample(Raw{}, 100, 5100));
         });
    test("exact queue capacity and oldest loss",
         []
         {
             Engine e("boot");
             prepare(e);
             for (uint64_t i = 1; i <= 101; ++i)
             {
                 sample(e, i * 5000);
             }
             check(e.state().pending == 100);
             check(e.state().lost == 1);
             auto w = e.take(505000);
             check(w && w->id == "boot:2");
         });
    test("in-flight event protected during overflow",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto w = e.take(5000);
             for (uint64_t i = 2; i <= 101; ++i)
             {
                 sample(e, i * 5000);
             }
             check(e.state().lost == 1);
             e.finish(w->id, 201, 505000);
             auto next = e.take(505001);
             check(next && next->id == "boot:3");
         });
    test("original payload preserved on retry",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto w = e.take(5000);
             e.finish(w->id, 0, 5000);
             check(!e.take(5500));
             e.synchronize(7000, 1767225610000LL);
             auto retry = e.take(8000);
             check(retry && retry->payload == w->payload && retry->id == w->id);
         });
    test("network offline monitoring and recovery",
         []
         {
             Engine e("boot");
             prepare(e);
             auto c = e.config();
             c.network = false;
             check(e.configure(c));
             sample(e, 5000);
             check(!e.take(5000));
             check(e.state().pending == 1);
             c.network = true;
             check(e.configure(c));
             auto w = e.take(6000);
             check(bool(w));
             e.finish(w->id, 201, 6000);
             check(e.state().pending == 0 && e.state().acknowledged == 1);
         });
    test("device identity cannot change pending events",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto c = e.config();
             c.device = "22222222-2222-4333-8444-555555555555";
             check(!e.configure(c));
         });
    test("UTC synchronization required",
         []
         {
             Engine e("boot");
             check(e.configure(ready()));
             sample(e, 5000);
             check(!e.take(5000));
             e.synchronize(6000, 1767225606000LL);
             auto w = e.take(6000);
             check(w && w->payload.find("2026-01-01T00:00:05.000Z") != std::string::npos);
         });
    test("invalid UTC rejected",
         []
         {
             Engine e("boot");
             prepare(e);
             e.synchronize(1, 1);
             check(e.state().clockReady);
             Engine fresh("boot");
             fresh.synchronize(0, 1);
             check(!fresh.state().clockReady);
         });
    test("200 duplicate acknowledgement retains independent log",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto w = e.take(5000);
             e.finish(w->id, 200, 5000);
             check(e.state().pending == 0 && e.state().logged == 1);
             check(e.logs().find("accepted") != std::string::npos);
         });
    test("401 pauses until configuration corrected",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto w = e.take(5000);
             e.finish(w->id, 401, 5000);
             check(e.state().paused && !e.take(100000));
             check(e.configure(e.config()));
             check(bool(e.take(100001)));
         });
    test("conflicting duplicate permanently rejected",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto w = e.take(5000);
             e.finish(w->id, 409, 5000);
             check(e.state().pending == 0 && e.state().rejected == 1);
         });
    test("server throttling retains payload",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto w = e.take(5000);
             e.finish(w->id, 429, 5000);
             check(e.state().pending == 1);
             check(!e.take(5001));
             check(e.take(7000)->payload == w->payload);
         });
    test("redirects pause rather than disclose credentials",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto w = e.take(5000);
             e.finish(w->id, 302, 5000);
             check(e.state().paused);
         });
    test("secrets absent from diagnostics",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             auto output = e.command("status") + e.command("config") + e.logs() + e.selftest();
             check(output.find(ready().key) == std::string::npos);
         });
    test("self-test validates logger and values",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             check(e.selftest().find("passed") != std::string::npos);
             e.loggingHealthy(false);
             check(e.selftest().find("FAILED") != std::string::npos);
             check(e.state().fault);
         });
    test("local log survives network acknowledgement",
         []
         {
             Engine e("boot");
             prepare(e);
             for (uint64_t i = 1; i <= 101; ++i)
             {
                 sample(e, i * 5000);
                 auto w = e.take(i * 5000);
                 e.finish(w->id, 201, i * 5000);
             }
             check(e.state().logged == 100 && e.state().logOverwrites == 1 && e.state().pending == 0);
         });
    test("command validation and language",
         []
         {
             Engine e("boot");
             check(e.command("set sample_ms -1").find("Invalid") != std::string::npos);
             e.command("lang uk");
             check(e.config().ukrainian);
             e.command("lang en");
             check(!e.config().ukrainian);
         });
    test("explicit discard preserves in-flight and counts losses",
         []
         {
             Engine e("boot");
             prepare(e);
             sample(e, 5000);
             sample(e, 10000);
             auto first = e.take(10000);
             e.command("discard pending");
             check(e.state().pending == 1 && e.state().lost == 1);
             e.finish(first->id, 201, 10000);
             check(e.state().pending == 0);
         });
    test("language emits actual UTF-8 Ukrainian",
         []
         {
             Engine e("boot");
             e.command("lang uk");
             check(e.command("status").find(u8"Стан") != std::string::npos);
         });
    test("fresh self-test is not a physical sensor claim",
         []
         {
             Engine e("boot");
             check(e.selftest().find("FAILED") != std::string::npos);
             prepare(e);
             sample(e, 5000);
             check(e.selftest().find("physical health not tested") != std::string::npos);
         });
    test("invalid sample produces a fault without an event",
         []
         {
             Engine e("boot");
             prepare(e);
             Raw raw;
             raw.humidity = 5000;
             check(!e.sample(raw, 100, 5000));
             check(e.state().fault && e.state().pending == 0);
         });
    test("backend DTO-compatible numeric serialization",
         []
         {
             Event event;
             event.id = "boot:1";
             event.values = {true, 44.1234, 5.12345, 1.12345};
             seal(event, 1767225600000LL);
             check(event.payload.find("\"humidity\":44.12") != std::string::npos);
             check(event.payload.find("\"waterLevel\":5.123") != std::string::npos);
             check(event.payload.find("\"flowRate\":1.123") != std::string::npos);
         });
    test("UTC formatting rejects invalid epochs",
         []
         {
             check(timestamp(0).empty());
             check(timestamp(-1).empty());
             check(timestamp(1767225600123LL) == "2026-01-01T00:00:00.123Z");
             Event invalid;
             seal(invalid, 0);
             check(invalid.payload.empty());
         });
    for (double expected : {0.0, 0.1, 1.0, 4.9, 5.0, 5.1, 10.0})
    {
        test(("aggregated flow " + std::to_string(expected)).c_str(),
             [expected]
             {
                 for (double phase : {0.0, 0.25, 0.9})
                 {
                     Processor processor;
                     Config config;
                     uint64_t now = 0;
                     double generated = phase;
                     uint64_t counted = 0;
                     for (int step = 0; step < 400; ++step)
                     {
                         const uint64_t elapsed = step % 3 == 0 ? 93 : (step % 3 == 1 ? 107 : 100);
                         now += elapsed;
                         generated += expected * config.pulsesPerLitre * elapsed / 60000.0;
                         const uint64_t total = static_cast<uint64_t>(generated);
                         Raw raw;
                         raw.pulses = total - counted;
                         counted = total;
                         auto value = processor.process(raw, elapsed, now, config);
                         check(bool(value));
                         if (now >= 5100)
                         {
                             check(std::fabs(value->flow - expected) <= 0.027);
                             if (expected == 0)
                             {
                                 close(value->flow, 0);
                             }
                             if (expected == 4.9)
                             {
                                 check(!emergency(*value, config));
                             }
                             if (expected == 5.1)
                             {
                                 check(emergency(*value, config));
                             }
                         }
                     }
                 }
             });
    }
    test("flow settles to zero after window and resets for calibration",
         []
         {
             Processor processor;
             Config config;
             Raw raw;
             raw.pulses = 75;
             close(processor.process(raw, 1000, 1000, config)->flow, 10);
             raw.pulses = 0;
             for (uint64_t t = 2000; t <= 6000; t += 1000)
             {
                 processor.process(raw, 1000, t, config);
             }
             close(processor.process(raw, 1000, 7000, config)->flow, 0);
             config.pulsesPerLitre = 600;
             raw.pulses = 10;
             close(processor.process(raw, 1000, 8000, config)->flow, 1);
         });
    test("invalid pulse intervals reset flow history",
         []
         {
             Processor processor;
             Config config;
             Raw raw;
             raw.pulses = 450;
             close(processor.process(raw, 1000, 1000, config)->flow, 60);
             raw.pulses = std::numeric_limits<uint64_t>::max();
             check(!processor.process(raw, 100, 1100, config));
             raw.pulses = 0;
             close(processor.process(raw, 100, 1200, config)->flow, 0);
         });
    test("UTC readiness is independent of HTTPS reachability",
         []
         {
             Engine engine("boot");
             prepare(engine);
             sample(engine, 5000);
             check(engine.state().clockReady && engine.state().networkUnavailable);
             auto first = engine.take(5000);
             check(first && engine.state().networkUnavailable);
             engine.finish(first->id, 0, 5000);
             check(engine.state().networkUnavailable);
             auto retry = engine.take(7000);
             check(retry && retry->payload == first->payload);
             engine.finish(retry->id, 201, 7001);
             check(!engine.state().networkUnavailable && engine.state().acknowledged == 1);
         });
    test("sampling and alarms continue while transmission waits",
         []
         {
             Engine engine("boot");
             prepare(engine);
             sample(engine, 5000);
             std::promise<Work> started;
             auto startedFuture = started.get_future();
             std::promise<void> release;
             auto releaseFuture = release.get_future();
             {
                 auto worker = std::async(std::launch::async,
                                          [&]
                                          {
                                              auto work = engine.take(5000);
                                              if (!work)
                                              {
                                                  started.set_exception(
                                                      std::make_exception_ptr(std::runtime_error("No work")));
                                                  return;
                                              }
                                              started.set_value(*work);
                                              releaseFuture.wait();
                                              engine.finish(work->id, 201, 26000);
                                          });
                 struct Release
                 {
                     std::promise<void> &signal;
                     ~Release()
                     {
                         signal.set_value();
                     }
                 } releaseGuard{release};
                 auto original = startedFuture.get();
                 Raw raw;
                 raw.contact = true;
                 for (uint64_t now = 5100; now <= 25000; now += 100)
                 {
                     engine.sample(raw, 100, now);
                 }
                 check(engine.state().emergency);
                 check(engine.state().pending == 5 && engine.state().acknowledged == 0);
                 check(!engine.take(25000));
                 check(engine.config().device == original.device);
             }
             check(engine.state().acknowledged == 1 && engine.state().pending == 4);
         });
    std::cout << "RESULT passed=" << passed << " failed=" << failed << '\n';
    return failed ? 1 : 0;
}
