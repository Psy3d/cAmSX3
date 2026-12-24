"""One card-name build of the cAm 3.0 (no dongle) set, for gen_player_names.py. Only reads the game folder.

    python -I build_name_v3.py <change_name.py in the game's CHANGE_PLAYER_NAME folder> <name> <out file>
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
tool, raw, out = sys.argv[1:]
spec = importlib.util.spec_from_file_location('change_name', tool)
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
tmp = out + '.tmp%d' % os.getpid()
m.build(m.NAMES.check_name(m.ID, raw), tmp)
os.replace(tmp, out)
