#include "LeakTrack.h"
#include <atomic>
#include <cstdlib>
#include <iostream>
#include <new>

namespace
{
std::atomic<bool> failNextAllocation{false};
}

// Fault injection is isolated in this executable; it never replaces the application's allocator.
void *operator new(std::size_t size)
{
    if (failNextAllocation.exchange(false))
    {
        throw std::bad_alloc();
    }
    if (void *memory = std::malloc(size == 0 ? 1 : size))
    {
        return memory;
    }
    throw std::bad_alloc();
}

void operator delete(void *memory) noexcept
{
    std::free(memory);
}

void operator delete(void *memory, std::size_t) noexcept
{
    std::free(memory);
}

int main()
{
    leaktrack::Engine engine(std::string(32, 'a'));
    leaktrack::Config config;
    config.device = "11111111-2222-4333-8444-555555555555";
    config.key = std::string(40, 'x');
    config.api = "https://localhost:8443";
    if (!engine.configure(config))
    {
        return 1;
    }
    engine.synchronize(0, 1767225600000LL);
    engine.sample(leaktrack::Raw{}, 100, 5000);
    bool allocationFailed = false;
    failNextAllocation = true;
    try
    {
        (void)engine.take(5000);
    }
    catch (const std::bad_alloc &)
    {
        allocationFailed = true;
    }
    failNextAllocation = false;
    auto retry = engine.take(5001);
    if (!allocationFailed || !retry || engine.state().pending != 1)
    {
        std::cerr << "FAIL allocation failure wedged the pending event\n";
        return 1;
    }
    engine.finish(retry->id, 201, 5002);
    if (engine.state().pending != 0 || engine.state().acknowledged != 1)
    {
        return 1;
    }
    std::cout << "PASS request allocation failure retains a retryable event\n";
}
