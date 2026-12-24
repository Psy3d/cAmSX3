// Stress test for rpcs3/Emu/Cell/SPULineCommit.h, on the PC. From the repo root, with MinGW on the PATH:
//   g++ -std=c++20 -O2 -mcx16 -msse4.1 -I rpcs3 -I . tools/camsx3/spu_line_commit_test.cpp -o test.exe && test.exe [seconds]
//
// Two "SPU" threads commit to one line under a lock (the reservation lock in the emulator) while a "PPU" thread makes plain
// 4-byte stores to words the SPUs only carry along. Checked:
//   - a PPU word never loses its store
//   - every successful commit counts exactly once, and a failed one leaves nothing behind
// "copy" is the older way (compare, then copy the line). It has to FAIL, or the test proves nothing.
// x86 orders memory more strictly than ARM, so this checks the logic, not the ARM fences.

#include "Emu/Cell/SPULineCommit.h"

#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <thread>

namespace
{
	struct alignas(128) line_t
	{
		u32 w[32];
	};

	line_t g_line;
	std::atomic<u32> g_res;
	std::atomic<bool> g_stop;

	u32 plain_load(const u32& v) { return __atomic_load_n(&v, __ATOMIC_ACQUIRE); }
	void plain_store(u32& v, u32 x) { __atomic_store_n(&v, x, __ATOMIC_SEQ_CST); }

	// Same words as the emulator would compare and copy
	bool commit_by_copy(line_t& mem, const line_t& from, const line_t& to)
	{
		for (u32 i = 0; i < 32; i++)
		{
			if (plain_load(mem.w[i]) != from.w[i]) return false;
		}

		for (u32 i = 0; i < 32; i++)
		{
			__atomic_store_n(&mem.w[i], to.w[i], __ATOMIC_RELEASE);
		}

		return true;
	}

	// Counters the SPUs raise: chunks 0, 3 and 6. PPU words: beside a counter (chunks 0 and 3) and in chunks 4 and 7, which never change.
	constexpr u32 c_counters[] = {0, 13, 27};
	constexpr u32 c_ppu_words[] = {2, 15, 17, 31};

	bool run(bool copy, f64 seconds)
	{
		g_line = {};
		g_res = 0;
		g_stop = false;

		std::atomic<u64> ok{0}, failed{0}, lost{0}, stores{0};

		const auto spu = [&]
		{
			while (!g_stop)
			{
				u32 zero = 0;

				if (!g_res.compare_exchange_weak(zero, 1))
				{
					continue;
				}

				line_t from, to;

				for (u32 i = 0; i < 32; i++)
				{
					from.w[i] = plain_load(g_line.w[i]);
				}

				to = from;

				for (const u32 c : c_counters)
				{
					to.w[c]++;
				}

				const bool done = copy ? commit_by_copy(g_line, from, to)
					: spu_line::commit(reinterpret_cast<u128*>(&g_line), reinterpret_cast<const u128*>(&from), reinterpret_cast<const u128*>(&to));

				(done ? ok : failed)++;
				g_res = 0;
			}
		};

		const auto ppu = [&]
		{
			// Values the SPUs never commit by themselves
			for (u32 n = 0x80000000; !g_stop; n++)
			{
				u32& word = g_line.w[c_ppu_words[n % std::size(c_ppu_words)]];
				plain_store(word, n);
				stores++;

				for (u32 i = 0; i < n % 64; i++)
				{
					if (plain_load(word) != n)
					{
						lost++;
						break;
					}
				}
			}
		};

		std::thread a(spu), b(spu), c(ppu);
		std::this_thread::sleep_for(std::chrono::duration<f64>(seconds));
		g_stop = true;
		a.join();
		b.join();
		c.join();

		bool counters = true;

		for (const u32 c : c_counters)
		{
			counters &= g_line.w[c] == static_cast<u32>(ok);
		}

		const bool pass = !lost && counters && ok && failed;

		std::printf("%-6s commits %llu, raced %llu, PPU stores %llu, LOST %llu, counters %s: %s\n", copy ? "copy" : "commit",
			static_cast<unsigned long long>(ok), static_cast<unsigned long long>(failed), static_cast<unsigned long long>(stores),
			static_cast<unsigned long long>(lost), counters ? "right" : "WRONG", pass ? "pass" : "FAIL");

		return pass;
	}
}

int main(int argc, char** argv)
{
	const f64 seconds = argc > 1 ? std::atof(argv[1]) : 10.;
	const bool old_way = run(true, seconds);
	const bool new_way = run(false, seconds);

	if (old_way)
	{
		std::printf("The old way passed too: this run shows nothing\n");
	}

	return new_way && !old_way ? 0 : 1;
}
