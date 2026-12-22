@echo off
rem cAmSX3: configure the Android core build on a Windows host (the Windows twin of configure.sh).
rem
rem Usage: android\configure-windows.cmd <android-sdk-dir> <build-dir>
rem Extra cmake arguments go in the CMAKE_EXTRA_ARGS environment variable.
rem
rem Needs: NDK 29.0.14206865 and CMake 3.30.5 in the SDK, Git for Windows (bash, for nested
rem FetchContent steps), a MinGW-w64 gcc (LLVM's host tablegen) and Python 3.
rem Set MINGW_BIN / GIT_ROOT to override where those are looked for.
rem Keep MinGW's bin folder on PATH when running ninja as well: LLVM's host tools (llvm-min-tblgen,
rem llvm-tblgen) are built with MinGW gcc and need libgcc_s_seh-1.dll / libstdc++-6.dll to run.
setlocal
set "SDK=%~1"
set "BUILD_DIR=%~2"
if "%SDK%"=="" goto usage
if "%BUILD_DIR%"=="" goto usage

if not defined NDK_VERSION set "NDK_VERSION=29.0.14206865"
if not defined CMAKE_VERSION set "CMAKE_VERSION=3.30.5"
if not defined ANDROID_API set "ANDROID_API=33"
if not defined ARM_MARCH set "ARM_MARCH=armv8.2-a+dotprod+fp16"
rem ThinLTO, as in ARMSX3's own release builds. USE_LTO=OFF links in seconds, for quick test builds.
if not defined USE_LTO set "USE_LTO=ON"

set "NDK=%SDK%\ndk\%NDK_VERSION%"
set "CM=%SDK%\cmake\%CMAKE_VERSION%\bin"
if not exist "%NDK%\build\cmake\android.toolchain.cmake" (echo NDK not found: %NDK% 1>&2 & exit /b 1)
if not exist "%CM%\cmake.exe" (echo cmake not found: %CM% 1>&2 & exit /b 1)

if not defined GIT_ROOT set "GIT_ROOT=C:\Program Files\Git"
set "PATH=%GIT_ROOT%\cmd;%GIT_ROOT%\bin;%GIT_ROOT%\usr\bin;%GIT_ROOT%\mingw64\bin;%GIT_ROOT%\ucrt64\bin;%PATH%"
set "GIT_EXEC_PATH=%GIT_ROOT%\mingw64\libexec\git-core"
if exist "%GIT_ROOT%\ucrt64\libexec\git-core" set "GIT_EXEC_PATH=%GIT_ROOT%\ucrt64\libexec\git-core"

if not defined MINGW_BIN set "MINGW_BIN=%LOCALAPPDATA%\mingw\mingw64\bin"
if not exist "%MINGW_BIN%\gcc.exe" (echo MinGW gcc not found in %MINGW_BIN% 1>&2 & exit /b 1)
set "PATH=%MINGW_BIN%;%PATH%"

set "PYTHON_EXE="
for /f "delims=" %%P in ('where python.exe 2^>nul') do if not defined PYTHON_EXE set "PYTHON_EXE=%%P"
if not defined PYTHON_EXE for /f "delims=" %%P in ('py -3 -c "import sys;print(sys.executable)" 2^>nul') do set "PYTHON_EXE=%%P"
if not defined PYTHON_EXE (echo Python 3 not found 1>&2 & exit /b 1)

"%CM%\cmake.exe" -S "%~dp0.." -B "%BUILD_DIR%" -G Ninja ^
  -DCMAKE_TOOLCHAIN_FILE="%NDK%\build\cmake\android.toolchain.cmake" ^
  -DANDROID_ABI=arm64-v8a ^
  -DANDROID_PLATFORM=android-%ANDROID_API% ^
  -DCMAKE_BUILD_TYPE=Release ^
  -DCMAKE_MAKE_PROGRAM="%CM%\ninja.exe" ^
  -DUSE_NATIVE_INSTRUCTIONS=OFF ^
  -DUSE_SDL=OFF ^
  -DUSE_SYSTEM_SDL=OFF ^
  -DUSE_GAMEMODE=OFF ^
  -DUSE_SYSTEM_LIBUSB=OFF ^
  -DUSE_SYSTEM_CURL=OFF ^
  -DUSE_SYSTEM_OPENCV=OFF ^
  -DUSE_SYSTEM_FFMPEG=OFF ^
  -DUSE_SYSTEM_ZLIB=ON ^
  -DUSE_DISCORD_RPC=OFF ^
  -DUSE_FAUDIO=OFF ^
  -DUSE_LIBEVDEV=OFF ^
  -DWITH_LLVM=ON ^
  -DBUILD_LLVM=ON ^
  -DSTATIC_LINK_LLVM=ON ^
  -DUSE_LTO=%USE_LTO% ^
  -DASMJIT_NO_SHM_OPEN=ON ^
  -DARMSX3_ARM_MARCH=%ARM_MARCH% ^
  -DPython3_EXECUTABLE="%PYTHON_EXE%" ^
  -DLLVM_HOST_TRIPLE=aarch64-linux-android ^
  "-DCROSS_TOOLCHAIN_FLAGS_NATIVE=-DCMAKE_C_COMPILER=%MINGW_BIN%\gcc.exe;-DCMAKE_CXX_COMPILER=%MINGW_BIN%\g++.exe" ^
  %CMAKE_EXTRA_ARGS%
exit /b %ERRORLEVEL%

:usage
echo Usage: %~nx0 ^<android-sdk-dir^> ^<build-dir^> 1>&2
exit /b 2
