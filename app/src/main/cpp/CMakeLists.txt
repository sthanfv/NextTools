cmake_minimum_required(VERSION 3.22.1)
project(nexttools_swappy LANGUAGES CXX)

# Enlaza el módulo Prefab oficial de Android Frame Pacing (Swappy)
find_package(games-frame-pacing REQUIRED CONFIG)

add_library(nexttools_swappy SHARED swappy_frame_pacer.cpp)

target_compile_features(nexttools_swappy PRIVATE cxx_std_17)

target_link_libraries(
  nexttools_swappy
  PRIVATE
    games-frame-pacing::swappy
    log
)
