#pragma once

#include "util/types.hpp"
#include "util/atomic.hpp"

#include <cstring>

// cAmSX3: commits an SPU's conditional store (PUTLLC) to a 128-byte line without stopping the PPU threads.
//
// The caller holds the line's reservation lock, so every other atomic on the line waits. What is left to race with is a
// plain PPU store (or a plain SPU transfer). The full lock keeps those out by parking every PPU thread for each commit.
// Comparing the line and then copying over it does not keep them out: a store that lands in between is lost.
//
// Here each 16-byte chunk that changes goes in with its own compare-and-swap, so a store that got there first makes the
// swap fail instead of being overwritten. Then the chunks that do not change are read again. If anything raced, the chunks
// already swapped are put back and the commit fails, as it would on the Cell when the line changes under a reservation.
//
// What this does not give, and the full lock does:
// - a plain read of several chunks can see part of a commit, or a commit that is about to be undone
// - while a commit is being undone, a plain store of exactly the value just committed cannot be told from ours, and a
//   store of 1 or 2 bytes keeps our bytes beside it in the same word
// Test: tools/camsx3/spu_line_commit_test.cpp
namespace spu_line
{
	constexpr u32 chunk_count = 8;

	inline bool same(const u128& a, const u128& b)
	{
		return std::memcmp(&a, &b, sizeof(u128)) == 0;
	}

	// Puts back the words of a chunk that still hold what was committed, and leaves those stored by somebody else since
	inline void undo_chunk(u128& mem, const u128& from, const u128& to)
	{
		u32 from_w[4], to_w[4];
		std::memcpy(from_w, &from, sizeof(from_w));
		std::memcpy(to_w, &to, sizeof(to_w));

		for (u128 cur = to;;)
		{
			u32 words[4];
			std::memcpy(words, &cur, sizeof(words));

			for (u32 w = 0; w < 4; w++)
			{
				if (words[w] == to_w[w])
				{
					words[w] = from_w[w];
				}
			}

			u128 next;
			std::memcpy(&next, words, sizeof(next));

			// A failed swap loads what the chunk holds now into cur
			if (atomic_storage<u128>::compare_exchange(mem, cur, next))
			{
				return;
			}
		}
	}

	// mem: the line (16-byte aligned), from: what the reservation read, to: what to store
	inline bool commit(u128* mem, const u128* from, const u128* to)
	{
		u32 changed = 0;
		u32 done = 0;
		bool raced = false;

		for (u32 i = 0; i < chunk_count; i++)
		{
			if (same(from[i], to[i]))
			{
				continue;
			}

			changed |= 1u << i;

			u128 expected = from[i];

			if (!atomic_storage<u128>::compare_exchange(mem[i], expected, to[i]))
			{
				raced = true;
				break;
			}

			done |= 1u << i;
		}

		if (!raced)
		{
			// The reads below must not pass the stores above: a PPU that stored to the line and then still saw the old
			// chunk has to be noticed here
			atomic_fence_seq_cst();

			for (u32 i = 0; i < chunk_count && !raced; i++)
			{
				raced = !(changed & (1u << i)) && !same(atomic_storage<u128>::observe(mem[i]), from[i]);
			}
		}

		if (!raced) [[likely]]
		{
			return true;
		}

		for (u32 i = chunk_count; i-- > 0;)
		{
			if (done & (1u << i))
			{
				undo_chunk(mem[i], from[i], to[i]);
			}
		}

		return false;
	}
}
