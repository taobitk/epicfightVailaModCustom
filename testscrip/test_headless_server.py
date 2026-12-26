#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Minecraft Forge Headless Server Test Runner
Hỗ trợ kiểm tra modpack không cần bật Client GUI:
- Phát hiện lỗi thiếu dependency, xung đột Mixin, lỗi script KubeJS.
- Tự động đọc cấu hình Prism Launcher (phiên bản MC, Forge, Java).
- Không làm rác thư mục modpack chính (sử dụng workspace server độc lập).
"""

import os
import sys
import json
import time
import shutil
import argparse
import subprocess
from pathlib import Path

# Đảm bảo console Windows in tiếng Việt UTF-8 không bị lỗi charmap
if sys.platform == "win32":
    try:
        sys.stdout.reconfigure(encoding='utf-8')
        sys.stderr.reconfigure(encoding='utf-8')
    except Exception:
        pass

# Màu sắc console cho Windows / Linux
COLOR_RESET = "\033[0m"
COLOR_GREEN = "\033[92m"
COLOR_YELLOW = "\033[93m"
COLOR_RED = "\033[91m"
COLOR_CYAN = "\033[96m"
COLOR_BOLD = "\033[1m"

def log_info(msg):
    print(f"{COLOR_CYAN}[INFO]{COLOR_RESET} {msg}")

def log_success(msg):
    print(f"{COLOR_GREEN}{COLOR_BOLD}[SUCCESS]{COLOR_RESET} {msg}")

def log_warn(msg):
    print(f"{COLOR_YELLOW}[WARN]{COLOR_RESET} {msg}")

def log_error(msg):
    print(f"{COLOR_RED}{COLOR_BOLD}[ERROR]{COLOR_RESET} {msg}")


def parse_instance(instance_dir: Path):
    """Đọc cấu hình instance của Prism Launcher để lấy MC version, Forge version, Java path."""
    mmc_pack_path = instance_dir / "mmc-pack.json"
    instance_cfg_path = instance_dir / "instance.cfg"

    if not mmc_pack_path.exists():
        raise FileNotFoundError(f"Không tìm thấy mmc-pack.json tại {instance_dir}")

    with open(mmc_pack_path, "r", encoding="utf-8") as f:
        mmc_data = json.load(f)

    mc_ver = None
    forge_ver = None
    for comp in mmc_data.get("components", []):
        if comp.get("uid") == "net.minecraft":
            mc_ver = comp.get("version")
        elif comp.get("uid") == "net.minecraftforge":
            forge_ver = comp.get("version")

    if not mc_ver or not forge_ver:
        raise ValueError(f"Không xác định được phiên bản Minecraft hoặc Forge trong {mmc_pack_path}")

    # Tìm Java path từ instance.cfg hoặc mặc định từ hệ thống
    java_bin = "java"
    if instance_cfg_path.exists():
        with open(instance_cfg_path, "r", encoding="utf-8", errors="ignore") as f:
            for line in f:
                if line.startswith("JavaPath="):
                    val = line.split("=", 1)[1].strip()
                    # Đổi javaw.exe thành java.exe nếu có
                    val = val.replace("javaw.exe", "java.exe")
                    if os.path.exists(val):
                        java_bin = val
                    break

    return mc_ver, forge_ver, java_bin


def find_forge_installer(mc_ver: str, forge_ver: str):
    """Tìm file forge installer trong cache của Prism Launcher hoặc thư mục người dùng."""
    user_home = Path.home()
    prism_libs = user_home / "AppData" / "Roaming" / "PrismLauncher" / "libraries"
    installer_path = prism_libs / "net" / "minecraftforge" / "forge" / f"{mc_ver}-{forge_ver}" / f"forge-{mc_ver}-{forge_ver}-installer.jar"

    if installer_path.exists():
        return installer_path

    # Tìm kiếm đệ quy dự phòng
    if prism_libs.exists():
        candidates = list(prism_libs.glob(f"**/forge-{mc_ver}-{forge_ver}-installer.jar"))
        if candidates:
            return candidates[0]

    return None


def setup_forge_server(server_dir: Path, mc_ver: str, forge_ver: str, java_bin: str):
    """Cài đặt Forge Dedicated Server nếu chưa có."""
    server_dir.mkdir(parents=True, exist_ok=True)
    run_bat = server_dir / "run.bat"
    has_win_args = bool(list(server_dir.glob("**/win_args.txt")))

    if run_bat.exists() and (server_dir / "libraries").exists() and has_win_args:
        log_info("Forge Dedicated Server đã được cài đặt sẵn tại workspace.")
        return

    installer = find_forge_installer(mc_ver, forge_ver)
    if not installer:
        log_error(f"Không tìm thấy forge installer cho {mc_ver}-{forge_ver}!")
        log_info(f"Vui lòng tải forge-{mc_ver}-{forge_ver}-installer.jar và đặt vào {server_dir}")
        sys.exit(1)

    log_info(f"Đang cài đặt Forge Dedicated Server ({mc_ver}-{forge_ver}) vào: {server_dir}...")
    log_info(f"Sử dụng installer: {installer}")

    cmd = [java_bin, "-jar", str(installer), "--installServer", str(server_dir)]
    proc = subprocess.run(cmd, cwd=str(server_dir), text=True)

    if proc.returncode != 0:
        log_error(f"Cài đặt Forge Server thất bại (exit code: {proc.returncode})")
        sys.exit(proc.returncode)

    log_success("Cài đặt Forge Dedicated Server thành công!")


def prepare_server_files(instance_dir: Path, server_dir: Path, copy_mode: bool = False):
    """Đồng bộ mods, config, kubejs từ instance sang server workspace."""
    # 1. Chấp nhận EULA
    eula_file = server_dir / "eula.txt"
    eula_file.write_text("eula=true\n", encoding="utf-8")

    # 2. Tạo server.properties cơ bản để test nhanh (tắt online-mode, giảm tải)
    server_prop = server_dir / "server.properties"
    if not server_prop.exists():
        server_prop.write_text(
            "online-mode=false\n"
            "spawn-protection=0\n"
            "max-tick-time=180000\n"
            "view-distance=6\n"
            "simulation-distance=4\n"
            "sync-chunk-writes=false\n",
            encoding="utf-8"
        )

    # 3. Đồng bộ các thư mục cần thiết
    mc_dir = instance_dir / "minecraft"
    if not mc_dir.exists():
        mc_dir = instance_dir

    # Danh sách các mod client-only (gây crash trên dedicated server)
    CLIENT_ONLY_PATTERNS = ["oculus"]
    targets = ["mods", "config", "kubejs", "defaultconfigs"]

    for folder_name in targets:
        src = mc_dir / folder_name
        dest = server_dir / folder_name

        if not src.exists():
            continue

        if folder_name == "mods":
            # Nếu trước đó dest là junction, gỡ junction
            if dest.is_symlink() or (os.name == 'nt' and dest.exists() and not dest.is_file()):
                try:
                    os.rmdir(dest)
                except OSError:
                    shutil.rmtree(dest, ignore_errors=True)

            dest.mkdir(parents=True, exist_ok=True)
            # Dọn các file jar cũ
            for old_f in dest.glob("*.jar"):
                try:
                    old_f.unlink()
                except Exception:
                    pass

            count = 0
            for mod_file in src.glob("*.jar"):
                name_lower = mod_file.name.lower()
                if any(p in name_lower for p in CLIENT_ONLY_PATTERNS):
                    log_info(f"Bỏ qua mod Client-Only (không chạy trên server): {mod_file.name}")
                    continue
                dest_file = dest / mod_file.name
                try:
                    os.link(mod_file, dest_file)
                except Exception:
                    shutil.copy2(mod_file, dest_file)
                count += 1
            log_info(f"Đã đồng bộ {count} mods vào server workspace")
            continue

        # Nếu đã tồn tại ở server
        if dest.exists() or dest.is_symlink():
            if dest.is_symlink() or dest.is_dir():
                try:
                    if dest.is_symlink() or (os.name == 'nt' and not dest.is_file()):
                        # Xóa junction/symlink cũ
                        if os.name == 'nt':
                            try:
                                os.rmdir(dest)
                            except OSError:
                                shutil.rmtree(dest, ignore_errors=True)
                        else:
                            os.unlink(dest)
                except Exception:
                    pass

        if copy_mode:
            log_info(f"Copying {folder_name} -> {dest}")
            shutil.copytree(src, dest, dirs_exist_ok=True)
        else:
            # Tạo Windows Directory Junction (không tốn dung lượng ổ cứng, cập nhật tức thì)
            try:
                if os.name == "nt":
                    cmd = f'cmd /c mklink /J "{dest}" "{src}"'
                    subprocess.run(cmd, shell=True, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                else:
                    dest.symlink_to(src, target_is_directory=True)
                log_info(f"Linked {folder_name} -> {src}")
            except Exception as e:
                log_warn(f"Không thể tạo junction ({e}), chuyển sang chế độ copy {folder_name}...")
                shutil.copytree(src, dest, dirs_exist_ok=True)


def run_headless_server(server_dir: Path, java_bin: str, ram: str, auto_stop: bool, timeout: int):
    """Khởi động Forge server với --nogui và theo dõi log thời gian thực."""
    user_jvm = server_dir / "user_jvm_args.txt"

    # Tìm file argument win_args.txt (Forge 1.20.1 thường nằm trong libraries/net/minecraftforge/forge/...)
    win_args_list = list(server_dir.glob("**/win_args.txt"))
    if not win_args_list:
        win_args_list = list(server_dir.glob("**/unix_args.txt"))
    if not win_args_list:
        log_error("Không tìm thấy win_args.txt trong thư mục server!")
        return False

    win_args = win_args_list[0]

    # Cấu hình RAM trong user_jvm_args.txt
    if user_jvm.exists():
        content = user_jvm.read_text(encoding="utf-8")
        lines = []
        for line in content.splitlines():
            if not line.startswith("-Xmx") and not line.startswith("-Xms"):
                lines.append(line)
        lines.append(f"-Xms{ram}")
        lines.append(f"-Xmx{ram}")
        user_jvm.write_text("\n".join(lines) + "\n", encoding="utf-8")

    log_info(f"Khởi động Dedicated Server (RAM: {ram}, nogui: True)...")
    log_info(f"Dùng Java 17: {java_bin}")
    log_info(f"Arguments: {win_args.relative_to(server_dir)}")
    log_info("=" * 60)

    # Chạy trực tiếp qua Java 17, bỏ qua run.bat để không bị dính lệnh 'pause' và không gọi nhầm Java 8 hệ thống
    cmd = [
        java_bin,
        "@user_jvm_args.txt",
        f"@{win_args}",
        "nogui"
    ]

    start_time = time.time()
    success = False
    crashed = False

    proc = subprocess.Popen(
        cmd,
        cwd=str(server_dir),
        stdin=subprocess.PIPE,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        bufsize=1
    )

    try:
        while True:
            line = proc.stdout.readline()
            if not line and proc.poll() is not None:
                break

            if line:
                cleaned = line.rstrip()
                # Highlight các dòng thông tin quan trọng
                if "ERROR" in cleaned or "FATAL" in cleaned or "Exception" in cleaned:
                    print(f"{COLOR_RED}{cleaned}{COLOR_RESET}")
                    if "Crash report" in cleaned or "Missing or unsupported" in cleaned:
                        crashed = True
                elif "WARN" in cleaned:
                    print(f"{COLOR_YELLOW}{cleaned}{COLOR_RESET}")
                elif "Done (" in cleaned and "For help, type" in cleaned:
                    print(f"{COLOR_GREEN}{COLOR_BOLD}{cleaned}{COLOR_RESET}")
                    success = True
                    log_success("SERVER ĐÃ LOAD THÀNH CÔNG TẤT CẢ MOD KHÔNG HỀ CRASH!")
                    if auto_stop:
                        log_info("Chế độ auto-stop kích hoạt: Đang gửi lệnh 'stop' để tắt server an toàn...")
                        try:
                            proc.stdin.write("stop\n")
                            proc.stdin.flush()
                        except Exception:
                            pass
                else:
                    print(cleaned)

                # Phát hiện crash sớm để dừng luôn thay vì chờ treo tiến trình
                if "Failed to start the minecraft server" in cleaned or "Crash Report UUID:" in cleaned:
                    crashed = True
                    log_error("Phát hiện Server crash! Đang ngắt tiến trình...")
                    time.sleep(1)
                    proc.kill()
                    break

            # Kiểm tra timeout
            if time.time() - start_time > timeout:
                log_warn(f"Đã đạt giới hạn timeout ({timeout}s)! Đang dừng server...")
                try:
                    proc.stdin.write("stop\n")
                    proc.stdin.flush()
                except Exception:
                    pass
                break

    except KeyboardInterrupt:
        log_warn("\nNgười dùng nhấn Ctrl+C, đang tắt server...")
        try:
            proc.stdin.write("stop\n")
            proc.stdin.flush()
            proc.wait(timeout=10)
        except Exception:
            proc.kill()

    exit_code = proc.wait()
    log_info("=" * 60)

    if success:
        log_success(f"Kết quả kiểm tra: HOÀN TOÀN TƯƠNG THÍCH (Exit code: {exit_code})")
        return True
    else:
        if crashed or exit_code != 0:
            log_error(f"Kết quả kiểm tra: CÓ LỖI HOẶC CRASH! (Exit code: {exit_code})")
            # Tìm file crash report mới nhất nếu có
            crash_dir = server_dir / "crash-reports"
            if crash_dir.exists():
                crashes = sorted(crash_dir.glob("crash-*.txt"), key=os.path.getmtime, reverse=True)
                if crashes:
                    log_error(f"File crash report chi tiết: {crashes[0]}")
        return False


def main():
    parser = argparse.ArgumentParser(
        description="Script kiểm tra Modpack Minecraft không đầu (Headless Dedicated Server)",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter
    )

    parser.add_argument(
        "--instance",
        "-i",
        type=Path,
        default=Path(r"c:\Users\8hung\AppData\Roaming\PrismLauncher\instances\newGame"),
        help="Đường dẫn đến instance Prism Launcher cần test"
    )

    parser.add_argument(
        "--server-dir",
        "-s",
        type=Path,
        default=Path(__file__).parent / "server_workspace",
        help="Thư mục làm việc độc lập của Dedicated Server (chống rác dự án chính)"
    )

    parser.add_argument(
        "--ram",
        "-r",
        type=str,
        default="3G",
        help="Dung lượng RAM cấp cho server test (ví dụ: 2G, 3G, 4G)"
    )

    parser.add_argument(
        "--timeout",
        "-t",
        type=int,
        default=240,
        help="Thời gian tối đa chờ server khởi động (giây)"
    )

    parser.add_argument(
        "--no-auto-stop",
        action="store_true",
        help="Không tự tắt sau khi load xong (giữ server chạy để nhập lệnh console)"
    )

    parser.add_argument(
        "--copy-mods",
        action="store_true",
        help="Copy toàn bộ mods thay vì tạo symlink/junction"
    )

    parser.add_argument(
        "--clean",
        action="store_true",
        help="Dọn dẹp thư mục world và logs trước khi test"
    )

    args = parser.parse_args()

    instance_path = args.instance.resolve()
    server_workspace = args.server_dir.resolve()

    log_info(f"Target Instance: {instance_path}")
    log_info(f"Server Workspace: {server_workspace}")

    # 1. Parse thông tin instance
    mc_ver, forge_ver, java_bin = parse_instance(instance_path)
    log_info(f"Minecraft: {mc_ver} | Forge: {forge_ver}")
    log_info(f"Java Runtime: {java_bin}")

    # 2. Xóa sạch world nếu yêu cầu
    if args.clean and server_workspace.exists():
        world_dir = server_workspace / "world"
        if world_dir.exists():
            log_info("Dọn dẹp thư mục world...")
            shutil.rmtree(world_dir, ignore_errors=True)

    # 3. Setup Forge Server
    setup_forge_server(server_workspace, mc_ver, forge_ver, java_bin)

    # 4. Chuẩn bị file đồng bộ
    prepare_server_files(instance_path, server_workspace, copy_mode=args.copy_mods)

    # 5. Chạy test
    auto_stop = not args.no_auto_stop
    ok = run_headless_server(server_workspace, java_bin, args.ram, auto_stop, args.timeout)

    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
