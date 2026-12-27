cmake_minimum_required(VERSION 3.16)
project(valhalla_supervisor CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()

# Real sysfs writes are NOT compiled in by default. Enabling this only
# makes the code path exist; a runtime gate file + dry_run=false are
# still required, and the simulation CLI never disables dry-run.
option(VALHALLA_ALLOW_SYSFS_WRITE "Compile in real sysfs write path (gate file still required)" OFF)
if(VALHALLA_ALLOW_SYSFS_WRITE)
  message(WARNING "VALHALLA_ALLOW_SYSFS_WRITE=ON: real sysfs write path compiled in. "
                  "Runtime gate file still required; do not enable casually.")
endif()

add_library(valhalla_supervisor_core
  src/sha256.cpp
  src/policy.cpp
  src/allowlist.cpp
  src/audit.cpp
  src/backend.cpp
  src/supervisor.cpp)
target_include_directories(valhalla_supervisor_core PUBLIC include)
target_compile_options(valhalla_supervisor_core PRIVATE -Wall -Wextra -Wpedantic)
if(VALHALLA_ALLOW_SYSFS_WRITE)
  target_compile_definitions(valhalla_supervisor_core PRIVATE VALHALLA_ALLOW_SYSFS_WRITE)
endif()

add_executable(valhalla-supervisor src/main.cpp)
target_link_libraries(valhalla-supervisor PRIVATE valhalla_supervisor_core)
target_compile_options(valhalla-supervisor PRIVATE -Wall -Wextra -Wpedantic)

include(CTest)
if(BUILD_TESTING)
  add_executable(valhalla-supervisor-tests tests/test_supervisor.cpp)
  target_link_libraries(valhalla-supervisor-tests PRIVATE valhalla_supervisor_core)
  target_compile_options(valhalla-supervisor-tests PRIVATE -Wall -Wextra -Wpedantic)
  add_test(NAME valhalla-supervisor-tests COMMAND valhalla-supervisor-tests)

  # The real write path is compiled ONLY into this test binary, which writes
  # exclusively under a temporary directory.
  get_target_property(VALHALLA_CORE_SOURCES valhalla_supervisor_core SOURCES)
  add_executable(valhalla-supervisor-realwrite-tests
    tests/test_real_write.cpp ${VALHALLA_CORE_SOURCES})
  target_include_directories(valhalla-supervisor-realwrite-tests PRIVATE include)
  target_compile_definitions(valhalla-supervisor-realwrite-tests PRIVATE VALHALLA_ALLOW_SYSFS_WRITE)
  target_compile_options(valhalla-supervisor-realwrite-tests PRIVATE -Wall -Wextra -Wpedantic)
  add_test(NAME valhalla-supervisor-realwrite-tests COMMAND valhalla-supervisor-realwrite-tests)

  # valhallad, whole: same rule, it only ever sees a copy of the Portal's
  # nodes in a temporary directory. The real one is built by Android.bp.
  add_library(valhallad-core STATIC ${VALHALLA_CORE_SOURCES} src/portal_backend.cpp src/daemon.cpp)
  target_include_directories(valhallad-core PUBLIC include)
  target_compile_definitions(valhallad-core PRIVATE VALHALLA_ALLOW_SYSFS_WRITE)
  target_compile_options(valhallad-core PRIVATE -Wall -Wextra -Wpedantic)
  add_executable(valhalla-daemon-tests tests/test_daemon.cpp)
  target_link_libraries(valhalla-daemon-tests PRIVATE valhallad-core)
  target_compile_options(valhalla-daemon-tests PRIVATE -Wall -Wextra -Wpedantic)
  add_test(NAME valhalla-daemon-tests COMMAND valhalla-daemon-tests)
  add_executable(valhallad src/valhallad.cpp)
  target_link_libraries(valhallad PRIVATE valhallad-core)
  target_compile_options(valhallad PRIVATE -Wall -Wextra -Wpedantic)

  # Turbo and touch: the rules run anywhere, the process needs Linux's uinput.
  add_executable(valhalla-input-tests tests/test_input_map.cpp src/input_map.cpp)
  target_include_directories(valhalla-input-tests PRIVATE include)
  target_compile_options(valhalla-input-tests PRIVATE -Wall -Wextra -Wpedantic)
  add_test(NAME valhalla-input-tests COMMAND valhalla-input-tests)
  add_executable(valhalla-input src/valhalla_input.cpp src/input_map.cpp)
  target_include_directories(valhalla-input PRIVATE include)
  target_compile_options(valhalla-input PRIVATE -Wall -Wextra)

  # config/profiles.json and tools/profile_plan.py must agree with policy.cpp.
  find_package(Python3 COMPONENTS Interpreter)
  if(Python3_FOUND)
    add_test(NAME valhalla-parity COMMAND Python3::Interpreter
      ${CMAKE_CURRENT_SOURCE_DIR}/tests/test_parity.py $<TARGET_FILE:valhalla-supervisor>)
    add_test(NAME valhallad-socket COMMAND Python3::Interpreter
      ${CMAKE_CURRENT_SOURCE_DIR}/tests/test_valhallad.py $<TARGET_FILE:valhallad>)
  endif()
endif()
