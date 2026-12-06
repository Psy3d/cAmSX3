#pragma once

#include "Emu/system_utils.hpp"
#include "Emu/Io/usb_device.h"
#include "Emu/Io/usio_types.h"

class usb_device_usio : public usb_device_emulated
{
public:
	usb_device_usio(const std::array<u8, 7>& location);
	~usb_device_usio();

	static std::shared_ptr<usb_device> make_instance(u32 controller_index, const std::array<u8, 7>& location);
	static u16 get_num_emu_devices();

	void control_transfer(u8 bmRequestType, u8 bRequest, u16 wValue, u16 wIndex, u16 wLength, u32 buf_size, u8* buf, UsbTransfer* transfer) override;
	void interrupt_transfer(u32 buf_size, u8* buf, u32 endpoint, UsbTransfer* transfer) override;

private:
	void load_backup();
	void save_backup();
	void translate_input_taiko();
	void translate_input_tekken();
	void emulate_card_reader(std::vector<u8>& buf, u16 reg);
	void tap_card(usz player);
	void usio_write(u8 channel, u16 reg, std::vector<u8>& data);
	void usio_read(u8 channel, u16 reg, u16 size);
	void usio_init(u8 channel, u16 reg, u16 size);

private:
	bool is_used = false;
	const std::string usio_backup_path = rpcs3::utils::get_hdd1_dir() + "/caches/usiobackup.bin";
	static constexpr const char usio_card_path[] = "%s/caches/usio_card_p%d.bin";
	std::vector<u8> response;

	std::array<usio_io_status, 2> m_io_status;

	// cAmSX3: input diagnostics for the gun games (see diag_input in usio.cpp). Logging only.
	void diag_input(const u64 (&digital)[2], bool pad0_connected, u32 pad0_held, u8 pad0_lx, u8 pad0_ly);
	u64 m_diag_start_ms = 0;
	u64 m_diag_next_ms = 0;
	u32 m_diag_polls = 0;
	u32 m_diag_live_polls = 0;
	u32 m_diag_held_or = 0;
	u64 m_diag_out_or[2]{};
	bool m_diag_was_connected = true;
};
