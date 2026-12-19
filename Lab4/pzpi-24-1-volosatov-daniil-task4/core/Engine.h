#pragma once
#include "Events.h"
#include <algorithm>
#include <deque>
#include <mutex>
#include <optional>
#include <sstream>
#include <string>
#include <utility>

namespace leaktrack
{
struct State
{
    bool emergency = false;
    bool fault = true;
    bool networkUnavailable = true;
    bool paused = false;
    bool clockReady = false;
    size_t pending = 0, logged = 0;
    uint64_t lost = 0;
    uint64_t rejected = 0;
    uint64_t acknowledged = 0;
    uint64_t logOverwrites = 0;
    Values values;
    Config config;
};

class Engine
{
    // Queue ownership, retry state and log updates form one synchronized state machine.
    mutable std::mutex mutex_;
    Config config_;
    Processor processor_;
    Values latest_;
    std::deque<Event> pending_;
    std::deque<LogEntry> log_;
    std::string boot_;
    uint64_t sequence_ = 0;
    uint64_t lastEvent_ = 0;
    uint64_t nextTry_ = 0;
    uint64_t lost_ = 0;
    uint64_t rejected_ = 0;
    uint64_t acked_ = 0;
    uint64_t overwrites_ = 0;
    bool sampled_ = false;
    bool invalid_ = false;
    bool loggingHealthy_ = true;
    bool inFlight_ = false;
    bool paused_ = false;
    bool link_ = false;
    unsigned attempts_ = 0;
    int64_t anchorUtc_ = 0;
    uint64_t anchorMono_ = 0;

    std::string text(const char *en, const char *uk) const
    {
        return config_.ukrainian ? uk : en;
    }

    void outcome(const std::string &id, const std::string &value)
    {
        for (auto &row : log_)
        {
            if (row.event.id == id)
            {
                row.outcome = value;
            }
        }
    }

    // Reconstruct pre-sync UTC only within this boot; sealed retry payloads remain immutable.
    void sealPending()
    {
        if (anchorUtc_ == 0)
        {
            return;
        }
        for (auto &event : pending_)
        {
            if (!event.payload.empty() || event.mono > anchorMono_)
            {
                continue;
            }
            int64_t utc = anchorUtc_ - static_cast<int64_t>(anchorMono_ - event.mono);
            if (utc < MinimumUtcMs)
            {
                continue;
            }
            seal(event, utc);
            for (auto &row : log_)
            {
                if (row.event.id == event.id)
                {
                    row.event = event;
                }
            }
        }
    }

    std::string discardPending()
    {
        std::lock_guard<std::mutex> lock(mutex_);
        auto first = pending_.begin();
        if (inFlight_)
        {
            ++first;
        }
        for (auto item = first; item != pending_.end(); ++item)
        {
            outcome(item->id, "explicit-discard");
            ++lost_;
        }
        pending_.erase(first, pending_.end());
        return text("Pending events discarded; in-flight event retained; losses recorded.", "Чергу очищено; "
                                                                                            "втрати "
                                                                                            "зареєстровано.");
    }

    std::string describeConfiguration()
    {
        const auto configuration = config();
        std::ostringstream out;
        out << "device=" << configuration.device << " api=" << configuration.api
            << " keyConfigured=" << !configuration.key.empty() << " sample_ms=" << configuration.sampleMs
            << " publish_ms=" << configuration.publishMs << " window=" << configuration.window
            << " debounce_ms=" << configuration.debounceMs << " level_scale_mm=" << configuration.levelScale
            << " pulses_per_litre=" << configuration.pulsesPerLitre
            << " humidity_alarm=" << configuration.humidityAlarm
            << " level_alarm_mm=" << configuration.levelAlarm
            << " flow_alarm_lpm=" << configuration.flowAlarm;
        return out.str();
    }

    std::string describeState()
    {
        const auto snapshot = state();
        const bool ukrainian = snapshot.config.ukrainian;
        const char *label = ukrainian ? "НОРМА" : "NORMAL";
        if (snapshot.emergency)
        {
            label = ukrainian ? "АВАРІЯ" : "EMERGENCY";
        }
        else if (snapshot.fault)
        {
            label = ukrainian ? "НЕСПРАВНІСТЬ" : "FAULT";
        }

        std::ostringstream out;
        out << (ukrainian ? "Стан: " : "State: ") << label << " alarm=" << snapshot.emergency
            << " fault=" << snapshot.fault << " network=" << (!snapshot.networkUnavailable)
            << " clock=" << snapshot.clockReady << " paused=" << snapshot.paused
            << " queue=" << snapshot.pending << " log=" << snapshot.logged << " lost=" << snapshot.lost
            << " rejected=" << snapshot.rejected << " accepted=" << snapshot.acknowledged
            << " logOverwrites=" << snapshot.logOverwrites;
        return out.str();
    }

public:
    explicit Engine(std::string boot) : boot_(std::move(boot))
    {
    }

    Config config() const
    {
        std::lock_guard<std::mutex> lock(mutex_);
        return config_;
    }

    bool configure(const Config &value)
    {
        std::lock_guard<std::mutex> lock(mutex_);
        // Work uses its captured device ID; configuration cannot reassign queued measurements.
        if (!value.valid() || ((!pending_.empty() || inFlight_) && value.device != config_.device))
        {
            return false;
        }
        config_ = value;
        paused_ = false;
        attempts_ = 0;
        nextTry_ = 0;
        return true;
    }

    void link(bool available)
    {
        std::lock_guard<std::mutex> lock(mutex_);
        link_ = available;
    }

    void loggingHealthy(bool healthy)
    {
        std::lock_guard<std::mutex> lock(mutex_);
        loggingHealthy_ = healthy;
    }

    void synchronize(uint64_t mono, int64_t utc)
    {
        if (utc < MinimumUtcMs || utc > MaximumUtcMs)
        {
            return;
        }
        std::lock_guard<std::mutex> lock(mutex_);
        anchorMono_ = mono;
        anchorUtc_ = utc;
        sealPending();
    }

    bool sample(const Raw &raw, uint64_t elapsedMs, uint64_t now)
    {
        std::lock_guard<std::mutex> lock(mutex_);
        auto value = processor_.process(raw, elapsedMs, now, config_);
        invalid_ = !value.has_value();
        if (!value)
        {
            return false;
        }
        latest_ = *value;
        sampled_ = true;
        if (now - lastEvent_ < config_.publishMs)
        {
            return false;
        }
        lastEvent_ = now;
        Event event;
        event.id = boot_ + ":" + std::to_string(++sequence_);
        event.device = config_.device;
        event.mono = now;
        event.values = *value;
        if (anchorUtc_ != 0 && now >= anchorMono_)
        {
            seal(event, anchorUtc_ + static_cast<int64_t>(now - anchorMono_));
        }
        if (log_.size() == Capacity)
        {
            log_.pop_front();
            ++overwrites_;
        }
        log_.push_back({event, "sampled"});
        if (event.device.empty())
        {
            outcome(event.id, "unprovisioned");
            ++lost_;
            return true;
        }
        if (pending_.size() == Capacity)
        {
            auto victim = pending_.begin();
            if (inFlight_)
            {
                ++victim;
            }
            outcome(victim->id, "overflow");
            pending_.erase(victim);
            ++lost_;
        }
        pending_.push_back(event);
        return true;
    }

    std::optional<Work> take(uint64_t now)
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!config_.provisioned() || !config_.network || paused_ || inFlight_ || pending_.empty() ||
            now < nextTry_)
        {
            return {};
        }
        sealPending();
        if (pending_.front().payload.empty())
        {
            return {};
        }
        auto &event = pending_.front();
        // Copying request strings can fail; do not claim the event until the copy succeeds.
        Work work{event.id, event.device, config_.api, config_.key, event.payload};
        inFlight_ = true;
        return work;
    }

    void finish(const std::string &id, int status, uint64_t now)
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!inFlight_ || pending_.empty() || pending_.front().id != id)
        {
            return;
        }
        inFlight_ = false;
        link_ = status != 0;
        if (status == 200 || status == 201)
        {
            outcome(id, "accepted");
            pending_.pop_front();
            ++acked_;
            attempts_ = 0;
            nextTry_ = 0;
        }
        else if (status == 401 || status == 403 || status == 404 || (status >= 300 && status < 400) ||
                 (status >= 200 && status < 300))
        {
            paused_ = true;
            outcome(id, "configuration-paused");
        }
        else if (status == 0 || status == 408 || status == 429 || status >= 500)
        {
            attempts_ = std::min(attempts_ + 1, MaximumRetryAttempts);
            nextTry_ = now + std::min<uint64_t>(MaximumRetryDelayMs, 1000ULL << (attempts_ - 1)) +
                       (sequence_ % RetryJitterRange);
            outcome(id, "retry");
        }
        else
        {
            outcome(id, "permanent-rejection");
            pending_.pop_front();
            ++rejected_;
            attempts_ = 0;
            nextTry_ = 0;
        }
    }

    State state() const
    {
        std::lock_guard<std::mutex> lock(mutex_);
        State value;
        value.config = config_;
        value.values = latest_;
        value.emergency = sampled_ && emergency(latest_, config_);
        value.fault =
            invalid_ || !loggingHealthy_ || !config_.provisioned() || !sampled_ || paused_ || anchorUtc_ == 0;
        value.networkUnavailable = !config_.network || !link_;
        value.paused = paused_;
        value.clockReady = anchorUtc_ != 0;
        value.pending = pending_.size();
        value.logged = log_.size();
        value.lost = lost_;
        value.rejected = rejected_;
        value.acknowledged = acked_;
        value.logOverwrites = overwrites_;
        return value;
    }

    std::string logs() const
    {
        std::lock_guard<std::mutex> lock(mutex_);
        std::ostringstream out;
        for (const auto &row : log_)
        {
            out << row.event.id << " mono=" << row.event.mono
                << " utc=" << (row.event.utc ? timestamp(row.event.utc) : "unknown") << " "
                << measurements(row.event.values) << " " << row.outcome << "\n";
        }
        return out.str();
    }

    std::string latestLog() const
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (log_.empty())
        {
            return {};
        }
        const auto &e = log_.back().event;
        return "{\"deviceId\":\"" + e.device + "\",\"eventIdentifier\":\"" + e.id +
               "\",\"monotonicMs\":" + std::to_string(e.mono) +
               ",\"utcKnown\":" + (e.utc ? "true" : "false") + ",\"measuredAt\":\"" +
               (e.utc ? timestamp(e.utc) : "") + "\"," + measurements(e.values) + "}";
    }

    std::string selftest()
    {
        std::lock_guard<std::mutex> lock(mutex_);
        bool pass = config_.valid() && sampled_ && !invalid_ && validValues(latest_) && loggingHealthy_ &&
                    pending_.size() <= Capacity && log_.size() <= Capacity;
        if (!pass)
        {
            return text("Self-test FAILED: check configuration, measurements and logging.",
                        "Самодіагностика: помилка конфігурації, даних "
                        "або журналу.");
        }
        // Probe the local logger without manufacturing a sensor event or claiming physical sensor health.
        Event probe;
        probe.id = "selftest";
        log_.push_back({probe, "logger-probe"});
        bool wrote = log_.back().event.id == "selftest";
        log_.pop_back();
        return wrote ? text("Self-test passed: measurement validity and local logger; physical health not "
                            "tested.",
                            "Дані та журнал перевірено; фізичний стан не "
                            "перевірявся.")
                     : text("Logger failure.", "Помилка журналу.");
    }

    std::string command(const std::string &line)
    {
        std::istringstream input(line);
        std::string verb;
        std::string name;
        std::string value;
        std::string extra;
        input >> verb;
        if (verb == "selftest")
        {
            return selftest();
        }
        if (verb == "logs")
        {
            return logs();
        }
        if (line == "discard pending")
        {
            return discardPending();
        }
        if (verb == "config")
        {
            return describeConfiguration();
        }
        if (verb == "status")
        {
            return describeState();
        }
        Config candidate = config();
        if (verb == "lang")
        {
            input >> value;
            if (value != "en" && value != "uk")
            {
                return "en | uk";
            }
            candidate.ukrainian = value == "uk";
        }
        else if (verb == "network")
        {
            input >> value;
            if (value != "on" && value != "off")
            {
                return candidate.ukrainian ? "Вкажіть on або off." : "Use on or off.";
            }
            candidate.network = value == "on";
        }
        else if (verb == "resume")
        {
            return configure(candidate)
                       ? (candidate.ukrainian ? "Передачу відновлено." : "Transmission resumed.")
                       : "Error";
        }
        else if (verb == "set")
        {
            input >> name >> value;
            if (value.empty() || (input >> extra))
            {
                return candidate.ukrainian ? "Неправильна команда." : "Invalid command.";
            }
            switch (detail::updateSetting(candidate, name, value))
            {
            case detail::SettingResult::InvalidNumber:
                return candidate.ukrainian ? "Неправильне число." : "Invalid number.";
            case detail::SettingResult::InvalidInterval:
                return candidate.ukrainian ? "Неправильний інтервал." : "Invalid interval.";
            case detail::SettingResult::UnknownSetting:
                return candidate.ukrainian ? "Невідомий параметр." : "Unknown setting.";
            case detail::SettingResult::Updated:
                break;
            }
        }
        else
        {
            return candidate.ukrainian
                       ? "Команди: config, status, logs, selftest, lang en|uk, network on|off, "
                         "resume, set <параметр> <значення>."
                       : "Commands: config, status, logs, selftest, lang en|uk, network on|off, "
                         "resume, set <setting> <value>.";
        }
        return configure(candidate)
                   ? (candidate.ukrainian ? "Конфігурацію прийнято." : "Configuration accepted.")
                   : (candidate.ukrainian ? "Відхилено: неправильне значення "
                                            "або зміна пристрою з чергою."
                                          : "Rejected: invalid value or device change with pending events.");
    }
};
}
