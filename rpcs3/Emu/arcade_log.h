#pragma once

// cAmSX3: a small plain-text diagnostics log for the Namco System 357/369 arcade setup
// (VFS USB dongles, USB device list, USIO board). Written to <config dir>/arcade_log.txt
// (on Android: the app's ps3 config folder), right next to vfs.yml, so it can be opened
// with any file manager. The app side (ArcadePack.kt) appends to the same file.

#include "Utilities/File.h"

#include <ctime>
#include <mutex>
#include <set>
#include <string>
#include <string_view>

namespace arcade_log
{
	inline std::string path()
	{
		return fs::get_config_dir(true) + "arcade_log.txt";
	}

	inline std::mutex& mutex()
	{
		static std::mutex m;
		return m;
	}

	inline void write(std::string_view line)
	{
		std::lock_guard lock(mutex());

		const std::string file_path = path();

		// Keep the file small: start over once it passes 512 KB.
		if (fs::stat_t st{}; fs::get_stat(file_path, st) && st.size > 512 * 1024)
		{
			fs::remove_file(file_path);
		}

		fs::file f(file_path, fs::write + fs::create + fs::append);
		if (!f)
		{
			return;
		}

		char stamp[32]{};
		const std::time_t now = std::time(nullptr);
		if (const std::tm* tm = std::localtime(&now))
		{
			std::strftime(stamp, sizeof(stamp), "%Y-%m-%d %H:%M:%S ", tm);
		}

		std::string text = std::string(stamp) + "[core] " + std::string(line) + "\n";
		f.write(text.data(), text.size());
	}

	// Same as write(), but each distinct line only once per app run (for calls games repeat a lot).
	inline void write_once(const std::string& line)
	{
		static std::mutex once_mutex;
		static std::set<std::string> seen;
		{
			std::lock_guard lock(once_mutex);
			if (!seen.insert(line).second)
				return;
		}
		write(line);
	}
}
