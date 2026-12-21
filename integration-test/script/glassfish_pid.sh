#!/bin/bash
# jps 依赖 /tmp/hsperfdata_*，容器重启后旧 perfdata 仍在，可能同时匹配到旧 PID 和新 PID，
# 拼接出多个进程号导致 jattach 报 "Process <拼接值> not found"。直接扫描 /proc 查找存活的 Java 进程。
for proc in /proc/[0-9]*; do
    [ -r "$proc/cmdline" ] || continue
    cmdline=$(tr '\0' ' ' < "$proc/cmdline" 2>/dev/null) || continue
    case "$cmdline" in
        *ASMain*|*GlassFishMain*)
            case "$cmdline" in
                *java*)
                    printf '%s' "${proc##*/}"
                    exit 0
                    ;;
            esac
            ;;
    esac
done
