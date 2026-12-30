#include "stdafx.h"
#include "VKGSRender.h"
#include "../Common/BufferUtils.h"
#include "../rsx_methods.h"
#include "vkutils/buffer_object.h"
#include "Emu/RSX/rsx_profiler.h"

#include <span>

#include "Emu/RSX/NV47/HW/context_accessors.define.h"

namespace
{
	// The vertex fetch reads attribute data through texel buffer views of VK_FORMAT_R8_UINT, one byte
	// per element, and a driver caps a view at maxTexelBufferElements. Old Mali drivers report 65536
	// (a Mali-G76 on r26p0 did), so the first draw with more than 64 KB of vertex data stopped the
	// renderer on a bare ensure, and the player was shown "Verification failed (object: 0x0)". Say
	// what happened instead. GameErrorNotice explains it in the player's language: it keys on
	// "GPU driver limit", so keep that wording.
	[[noreturn]] void throw_vertex_view_limit(usz needed, u32 allowed)
	{
		fmt::throw_exception("GPU driver limit: a draw needs %u KB of vertex data and this driver allows %u KB",
			static_cast<u32>((needed + 1023) / 1024), allowed / 1024);
	}
}

namespace vk
{
	std::pair<VkPrimitiveTopology, bool> get_appropriate_topology(rsx::primitive_type mode)
	{
		switch (mode)
		{
		case rsx::primitive_type::lines:
			return { VK_PRIMITIVE_TOPOLOGY_LINE_LIST, false };
		case rsx::primitive_type::line_loop:
			return { VK_PRIMITIVE_TOPOLOGY_LINE_STRIP, true };
		case rsx::primitive_type::line_strip:
			return { VK_PRIMITIVE_TOPOLOGY_LINE_STRIP, false };
		case rsx::primitive_type::points:
			return { VK_PRIMITIVE_TOPOLOGY_POINT_LIST, false };
		case rsx::primitive_type::triangles:
			return { VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, false };
		case rsx::primitive_type::triangle_strip:
		case rsx::primitive_type::quad_strip:
			return { VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP, false };
		case rsx::primitive_type::triangle_fan:
#ifndef __APPLE__
			return { VK_PRIMITIVE_TOPOLOGY_TRIANGLE_FAN, false };
#endif
		case rsx::primitive_type::quads:
		case rsx::primitive_type::polygon:
			return { VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, true };
		default:
			fmt::throw_exception("Unsupported primitive topology 0x%x", static_cast<u8>(mode));
		}
	}

	bool is_primitive_native(rsx::primitive_type mode)
	{
		return !get_appropriate_topology(mode).second;
	}

	VkIndexType get_index_type(rsx::index_array_type type)
	{
		switch (type)
		{
		case rsx::index_array_type::u32:
			return VK_INDEX_TYPE_UINT32;
		case rsx::index_array_type::u16:
			return VK_INDEX_TYPE_UINT16;
		}
		fmt::throw_exception("Invalid index array type (%u)", static_cast<u8>(type));
	}
}

namespace
{
	std::tuple<u32, std::tuple<VkDeviceSize, VkIndexType>> generate_emulating_index_buffer(
		const rsx::draw_clause& clause, u32 vertex_count,
		vk::data_heap& m_index_buffer_ring_info)
	{
		u32 index_count = get_index_count(clause.primitive, vertex_count);
		u32 upload_size = index_count * sizeof(u32);

		VkDeviceSize offset_in_index_buffer = m_index_buffer_ring_info.alloc<256>(upload_size);
		void* buf = m_index_buffer_ring_info.map(offset_in_index_buffer, upload_size);

		g_fxo->get<rsx::dma_manager>().emulate_as_indexed(buf, clause.primitive, vertex_count);

		m_index_buffer_ring_info.unmap();
		return std::make_tuple(
			index_count, std::make_tuple(offset_in_index_buffer, VK_INDEX_TYPE_UINT32));
	}

	struct vertex_input_state
	{
		VkPrimitiveTopology native_primitive_type;
		bool index_rebase;
		u32 min_index;
		u32 max_index;
		u32 vertex_draw_count;
		u32 vertex_index_offset;
		std::optional<std::tuple<VkDeviceSize, VkIndexType>> index_info;
	};

	struct draw_command_visitor
	{
		draw_command_visitor(rsx::context* ctx, vk::data_heap& index_buffer_ring_info, rsx::vertex_input_layout& layout)
			: m_ctx(ctx)
			, m_index_buffer_ring_info(index_buffer_ring_info)
			, m_vertex_layout(layout)
		{
		}

		vertex_input_state operator()(const rsx::draw_array_command& /*command*/)
		{
			const auto [prims, primitives_emulated] = vk::get_appropriate_topology(REGS(m_ctx)->current_draw_clause.primitive);
			const u32 vertex_count = REGS(m_ctx)->current_draw_clause.get_elements_count();
			const u32 min_index = REGS(m_ctx)->current_draw_clause.min_index();
			const u32 max_index = (min_index + vertex_count) - 1;

			if (primitives_emulated)
			{
				u32 index_count;
				std::optional<std::tuple<VkDeviceSize, VkIndexType>> index_info;

				std::tie(index_count, index_info) =
					generate_emulating_index_buffer(REGS(m_ctx)->current_draw_clause,
						vertex_count, m_index_buffer_ring_info);

				return{ prims, false, min_index, max_index, index_count, 0, index_info };
			}

			return{ prims, false, min_index, max_index, vertex_count, 0, {} };
		}

		vertex_input_state operator()(const rsx::draw_indexed_array_command& command)
		{
			const auto& input_assembly = m_ctx->draw_state.input_assembly;
			const auto primitive = REGS(m_ctx)->current_draw_clause.primitive;
			const auto [prims, primitives_emulated] = vk::get_appropriate_topology(primitive);
			const bool emulate_restart = input_assembly.restart_index_enabled && vk::emulate_primitive_restart(primitive);

			rsx::index_array_type index_type = REGS(m_ctx)->current_draw_clause.is_immediate_draw ?
				rsx::index_array_type::u32 :
				input_assembly.index_type;

			u32 type_size = get_index_type_size(index_type);

			u32 index_count = REGS(m_ctx)->current_draw_clause.get_elements_count();
			if (primitives_emulated)
				index_count = get_index_count(primitive, index_count);
			u32 upload_size = index_count * type_size;

			if (emulate_restart) upload_size *= 2;

			if (rsx::prof::enabled()) [[unlikely]] rsx::prof::g_index_bytes += upload_size;

			VkDeviceSize offset_in_index_buffer = m_index_buffer_ring_info.alloc<64>(upload_size);
			void* buf = m_index_buffer_ring_info.map(offset_in_index_buffer, upload_size);

			std::span<std::byte> dst;
			stx::single_ptr<std::byte[]> tmp;
			if (emulate_restart)
			{
				tmp = stx::make_single<std::byte[], false, 64>(upload_size);
				dst = std::span<std::byte>(tmp.get(), upload_size);
			}
			else
			{
				dst = std::span<std::byte>(static_cast<std::byte*>(buf), upload_size);
			}

			/**
			* Upload index (and expands it if primitive type is not natively supported).
			*/
			u32 min_index, max_index;
			std::tie(min_index, max_index, index_count) = write_index_array_data_to_buffer(
				dst,
				command.raw_index_buffer, index_type,
				REGS(m_ctx)->current_draw_clause.primitive,
				input_assembly.restart_index_enabled,
				input_assembly.restart_index,
				[](auto prim) { return !vk::is_primitive_native(prim); });

			if (min_index > max_index ||
				(min_index == max_index && primitive != rsx::primitive_type::points))
			{
				// empty set, do not draw
				m_index_buffer_ring_info.unmap();
				return{ prims, false, 0, 0, 0, 0, {} };
			}

			if (emulate_restart)
			{
				if (index_type == rsx::index_array_type::u16)
				{
					index_count = rsx::remove_restart_index(static_cast<u16*>(buf), reinterpret_cast<u16*>(tmp.get()), index_count, u16{umax});
				}
				else
				{
					index_count = rsx::remove_restart_index(static_cast<u32*>(buf), reinterpret_cast<u32*>(tmp.get()), index_count, u32{umax});
				}
			}

			m_index_buffer_ring_info.unmap();

			std::optional<std::tuple<VkDeviceSize, VkIndexType>> index_info =
				std::make_tuple(offset_in_index_buffer, vk::get_index_type(index_type));

			const auto index_offset = REGS(m_ctx)->vertex_data_base_index();
			return {prims, true, min_index, max_index, index_count, index_offset, index_info};
		}

		vertex_input_state operator()(const rsx::draw_inlined_array& /*command*/)
		{
			auto &draw_clause = REGS(m_ctx)->current_draw_clause;
			const auto [prims, primitives_emulated] = vk::get_appropriate_topology(draw_clause.primitive);

			const auto stream_length = REGS(m_ctx)->current_draw_clause.inline_vertex_array.size();
			const u32 vertex_count = u32(stream_length * sizeof(u32)) / m_vertex_layout.interleaved_blocks[0]->attribute_stride;

			if (!primitives_emulated)
			{
				return{ prims, false, 0, vertex_count - 1, vertex_count, 0, {} };
			}

			u32 index_count;
			std::optional<std::tuple<VkDeviceSize, VkIndexType>> index_info;
			std::tie(index_count, index_info) = generate_emulating_index_buffer(draw_clause, vertex_count, m_index_buffer_ring_info);
			return{ prims, false, 0, vertex_count - 1, index_count, 0, index_info };
		}

	private:
		rsx::context* m_ctx;
		vk::data_heap& m_index_buffer_ring_info;
		rsx::vertex_input_layout& m_vertex_layout;
	};
}

vk::vertex_upload_info VKGSRender::upload_vertex_data()
{
	draw_command_visitor visitor(m_ctx, m_index_buffer_ring_info, m_vertex_layout);
	auto result = std::visit(visitor, RSX(m_ctx)->draw_processor()->get_draw_command(*REGS(m_ctx)));

	const u32 vertex_count = (result.max_index - result.min_index) + 1;
	u32 vertex_base = result.min_index;
	u32 index_base = 0;

	if (result.index_rebase)
	{
		vertex_base = rsx::get_index_from_base(vertex_base, REGS(m_ctx)->vertex_data_base_index());
		index_base = result.min_index;
	}

	//Do actual vertex upload
	auto required = RSX(m_ctx)->draw_processor()->calculate_memory_requirements(m_vertex_layout, vertex_base, vertex_count);
	u32 persistent_range_base = -1, volatile_range_base = -1;
	usz persistent_offset = -1, volatile_offset = -1;

	// cAmSX3: more vertex data than the console has memory is no real draw but garbage in its indices or its
	// setup. T6BR asked for 1.8 GB once while loading a fight (RG 477V), which ended the RSX thread on the
	// view limit below. Leave the draw out, as other malformed vertex setups are, and say what it was.
	// The indices were floats (-30000.0 and the like): the index buffer held other data at that moment. The sizes are
	// 32 bit and wrap with counts like that, so the count is checked too: past 64M vertices none fit in the console.
	// A view limit under 64 MB (old drivers) still stops with its message, as real draws can need more than that.
	const u32 draw_limit = std::max<u32>(m_texbuffer_view_size, 64 * 0x100000);
	if (vertex_count > 0x4000000 || required.first > draw_limit || required.second > draw_limit) [[unlikely]]
	{
		static u32 s_reports = 0;
		if (s_reports++ < 40)
		{
			const auto& clause = REGS(m_ctx)->current_draw_clause;
			const auto& input_assembly = m_ctx->draw_state.input_assembly;
			rsx_log.error("Draw left out: it needs %uM of vertex data (get=0x%x, command %u, primitive %u, %u elements, index type %u, indices 0x%x-0x%x, vertices %u from %u, %u blocks)",
				static_cast<u32>((u64{required.first} + required.second) / 0x100000), RSX(m_ctx)->fifo_ctrl->get_pos(),
				static_cast<u32>(clause.command), static_cast<u32>(clause.primitive), clause.get_elements_count(),
				static_cast<u32>(input_assembly.index_type), result.min_index, result.max_index, vertex_count, vertex_base,
				::size32(m_vertex_layout.interleaved_blocks));
		}

		return { result.native_primitive_type, 0, 0, 0, 0, 0, persistent_range_base, volatile_range_base, {} };
	}

	if (required.first > 0)
	{
		//Check if cacheable
		//Only data in the 'persistent' block may be cached
		//TODO: make vertex cache keep local data beyond frame boundaries and hook notify command
		bool in_cache = false;
		bool to_store = false;
		u32  storage_address = -1;

		m_ctx->stats.vertex_cache_request_count++;

		if (m_vertex_layout.interleaved_blocks.size() == 1 &&
			REGS(m_ctx)->current_draw_clause.command != rsx::draw_command::inlined_array)
		{
			const auto data_offset = (vertex_base * m_vertex_layout.interleaved_blocks[0]->attribute_stride);
			storage_address = m_vertex_layout.interleaved_blocks[0]->real_offset_address + data_offset;

			if (auto cached = res()->vertex_cache->find_vertex_range(storage_address, required.first))
			{
				ensure(cached->local_address == storage_address);

				in_cache = true;
				persistent_range_base = cached->offset_in_heap;
			}
			else
			{
				to_store = true;
			}
		}

		if (!in_cache)
		{
			m_ctx->stats.vertex_cache_miss_count++;
			if (rsx::prof::enabled()) [[unlikely]] rsx::prof::g_vertex_bytes += required.first;

			persistent_offset = static_cast<u32>(m_attrib_ring_info.alloc<256>(required.first));
			persistent_range_base = static_cast<u32>(persistent_offset);

			if (to_store)
			{
				//store ref in vertex cache
				res()->vertex_cache->store_range(storage_address, required.first, static_cast<u32>(persistent_offset));
			}
		}
	}

	if (required.second > 0)
	{
		if (rsx::prof::enabled()) [[unlikely]] rsx::prof::g_vertex_bytes += required.second;
		volatile_offset = static_cast<u32>(m_attrib_ring_info.alloc<256>(required.second));
		volatile_range_base = static_cast<u32>(volatile_offset);
	}

	// cAmSX3: see rsx::vertex_cache::vertex_check. Only meaningful with Multithreaded RSX off (the copy is done here then).
	const char* check_src = nullptr;
	u64 check_hash = 0;
	static std::vector<char> check_copy;
	if (rsx::vertex_cache::vertex_check::mode() && required.first && persistent_offset != umax && m_vertex_layout.interleaved_blocks.size() == 1 &&
		REGS(m_ctx)->current_draw_clause.command != rsx::draw_command::inlined_array) [[unlikely]]
	{
		const u32 stride = m_vertex_layout.interleaved_blocks[0]->attribute_stride;
		check_src = vm::get_super_ptr<char>(m_vertex_layout.interleaved_blocks[0]->real_offset_address + vertex_base * stride);
		check_hash = rsx::vertex_cache::vertex_check::hash(check_src, required.first);
		check_copy.assign(check_src, check_src + required.first);
		rsx::vertex_cache::vertex_check::uploads++;
		rsx::vertex_cache::vertex_check::zero += rsx::vertex_cache::vertex_check::mostly_zero(check_src, required.first, stride);
	}

	//Write all the data once if possible
	if (required.first && required.second && volatile_offset > persistent_offset)
	{
		//Do this once for both to save time on map/unmap cycles
		const usz block_end = (volatile_offset + required.second);
		const usz block_size = block_end - persistent_offset;
		const usz volatile_offset_in_block = volatile_offset - persistent_offset;

		void *block_mapping = m_attrib_ring_info.map(persistent_offset, block_size);
		RSX(m_ctx)->draw_processor()->write_vertex_data_to_memory(m_vertex_layout, vertex_base, vertex_count, block_mapping, static_cast<char*>(block_mapping) + volatile_offset_in_block);
		m_attrib_ring_info.unmap();
	}
	else
	{
		if (required.first > 0 && persistent_offset != umax)
		{
			void *persistent_mapping = m_attrib_ring_info.map(persistent_offset, required.first);
			RSX(m_ctx)->draw_processor()->write_vertex_data_to_memory(m_vertex_layout, vertex_base, vertex_count, persistent_mapping, nullptr);
			m_attrib_ring_info.unmap();
		}

		if (required.second > 0)
		{
			void *volatile_mapping = m_attrib_ring_info.map(volatile_offset, required.second);
			RSX(m_ctx)->draw_processor()->write_vertex_data_to_memory(m_vertex_layout, vertex_base, vertex_count, nullptr, volatile_mapping);
			m_attrib_ring_info.unmap();
		}
	}

	if (rsx::vertex_cache::vertex_check::mode()) [[unlikely]]
	{
		using check = rsx::vertex_cache::vertex_check;
		if (check_src && check::hash(check_src, required.first) != check_hash)
		{
			check::torn++;

			// Where in the range it changed, and from what to what
			const u32 size = required.first;
			u32 lo = 0, hi = size;
			while (lo < size && check_copy[lo] == check_src[lo]) lo++;
			while (hi > lo && check_copy[hi - 1] == check_src[hi - 1]) hi--;

			static u32 s_lines = 0;
			if (lo < size && s_lines++ < 400)
			{
				const u32 at = lo & ~3u;
				be_t<u32> was[3]{}, now[3]{};
				std::memcpy(was, check_copy.data() + at, std::min<u32>(12, size - at));
				std::memcpy(now, check_src + at, std::min<u32>(12, size - at));
				rsx_log.warning("Vertex check: 0x%x size=0x%x stride=%u changed at 0x%x-0x%x, %08x %08x %08x -> %08x %08x %08x",
					vm::try_get_addr(check_src).first, size, m_vertex_layout.interleaved_blocks[0]->attribute_stride, lo, hi,
					+was[0], +was[1], +was[2], +now[0], +now[1], +now[2]);
			}
		}

		static u64 s_last = 0;
		if (const u64 now = get_system_time(); now - s_last >= 1'000'000)
		{
			s_last = now;
			if (check::stale || check::torn || check::zero)
			{
				rsx_log.warning("Vertex check, last second or more: %u cached of which %u changed, %u uploads of which %u changed while copying, %u mostly zero",
					check::hits, check::stale, check::uploads, check::torn, check::zero);
			}
			check::hits = check::stale = check::uploads = check::torn = check::zero = 0;
		}
	}

	if (vk::test_status_interrupt(vk::heap_changed))
	{
		// Check for validity
		if (m_persistent_attribute_storage &&
			m_persistent_attribute_storage->info.buffer != m_attrib_ring_info.heap->value)
		{
			vk::get_resource_manager()->dispose(m_persistent_attribute_storage);
		}

		if (m_volatile_attribute_storage &&
			m_volatile_attribute_storage->info.buffer != m_attrib_ring_info.heap->value)
		{
			vk::get_resource_manager()->dispose(m_volatile_attribute_storage);
		}

		// Only a buffer that was replaced needs a new binding. The others are bound through a window that
		// starts where load_program_env left it, and their offsets count from there. Putting them all back to
		// the start of their heap moved every offset, and until its state was next uploaded (often not before
		// the next frame) each draw read the wrong viewport, constants and fragment state. One heap growing in
		// the middle of a frame blacked out the rest of that frame.
		const auto rebind = [](VkDescriptorBufferInfoEx& info, const vk::data_heap& ring)
		{
			if (info.buffer != ring.heap->value)
			{
				info = { *ring.heap, 0, VK_WHOLE_SIZE };
			}
		};

		rebind(m_vertex_env_buffer_info, m_vertex_env_ring_info);
		rebind(m_vertex_constants_buffer_info, m_transform_constants_ring_info);
		rebind(m_fragment_env_buffer_info, m_fragment_env_ring_info);
		rebind(m_fragment_texture_params_buffer_info, m_fragment_texture_params_ring_info);
		rebind(m_raster_env_buffer_info, m_raster_env_ring_info);
		rebind(m_vertex_layout_stream_info, m_vertex_layout_ring_info);
		rebind(m_fragment_constants_buffer_info, m_fragment_constants_ring_info);

		vk::clear_status_interrupt(vk::heap_changed);
	}

	if (persistent_range_base != umax)
	{
		if (!m_persistent_attribute_storage || !m_persistent_attribute_storage->in_range(persistent_range_base, required.first, persistent_range_base))
		{
			if (m_texbuffer_view_size < required.first) [[unlikely]]
			{
				throw_vertex_view_limit(required.first, m_texbuffer_view_size);
			}
			vk::get_resource_manager()->dispose(m_persistent_attribute_storage);

			//View 64M blocks at a time (different drivers will only allow a fixed viewable heap size, 64M should be safe)
			const usz view_size = (persistent_range_base + m_texbuffer_view_size) > m_attrib_ring_info.size() ? m_attrib_ring_info.size() - persistent_range_base : m_texbuffer_view_size;
			m_persistent_attribute_storage = std::make_unique<vk::buffer_view>(*m_device, m_attrib_ring_info.heap->value, VK_FORMAT_R8_UINT, persistent_range_base, view_size);
			persistent_range_base = 0;
		}
	}

	if (volatile_range_base != umax)
	{
		if (!m_volatile_attribute_storage || !m_volatile_attribute_storage->in_range(volatile_range_base, required.second, volatile_range_base))
		{
			if (m_texbuffer_view_size < required.second) [[unlikely]]
			{
				throw_vertex_view_limit(required.second, m_texbuffer_view_size);
			}
			vk::get_resource_manager()->dispose(m_volatile_attribute_storage);

			const usz view_size = (volatile_range_base + m_texbuffer_view_size) > m_attrib_ring_info.size() ? m_attrib_ring_info.size() - volatile_range_base : m_texbuffer_view_size;
			m_volatile_attribute_storage = std::make_unique<vk::buffer_view>(*m_device, m_attrib_ring_info.heap->value, VK_FORMAT_R8_UINT, volatile_range_base, view_size);
			volatile_range_base = 0;
		}
	}

	return{ result.native_primitive_type,                 // Primitive
			result.vertex_draw_count,                     // Vertex count
			vertex_count,                                 // Allocated vertex count
			vertex_base,                                  // First vertex in stream
			index_base,                                   // Index of vertex at data location 0
			result.vertex_index_offset,                   // Index offset
			persistent_range_base, volatile_range_base,   // Binding range
			result.index_info };                          // Index buffer info
}
