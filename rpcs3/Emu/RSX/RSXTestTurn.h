#pragma once

#include <cstdlib>
#include <ctime>

#include "util/atomic.hpp"

// cAmSX3: compares settings inside ONE fight. Tekken 6 BR's smeared frames depend on the stage and the fighters, so
// two fights cannot be compared. CAMSX3_TURN="01" in driver_env.txt takes turns of 5 s by the wall clock:
// digit = (unix time / 5) % count, so a video's start time tells which turn a frame belongs to.
//   0 = as normal                          1 = 200 us wake-up delay when the RSX stops waiting
//   2 = packets read one by one            3 = offloaded copies finished in thread::sync()
//   4 = full GPU barrier after each pass   5 = load barrier when a semaphore wait ends
//   6 = GET says what has run, not what has been fetched
//   7 = commands fetched 1 KB ahead at most, as upstream (4 KB otherwise)
//   8 = commands fetched again after every semaphore wait
//   z = no ZCull occlusion queries         w = no Write Color Buffers (Vulkan)
namespace rsx::test_turn
{
	inline atomic_t<char> g_mode = '0';

	inline bool is(char mode)
	{
		return g_mode.observe() == mode;
	}

	// Called from thread::sync() and the semaphore waits, a few times a frame at least
	inline void update()
	{
		static const char* const s_modes = std::getenv("CAMSX3_TURN");

		if (!s_modes || !*s_modes) [[likely]]
		{
			return;
		}

		usz count = 0;
		while (s_modes[count]) count++;

		g_mode.release(s_modes[(static_cast<u64>(std::time(nullptr)) / 5) % count]);
	}
}
