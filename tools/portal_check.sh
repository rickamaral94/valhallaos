#!/system/bin/sh
# Somente leitura: mostra o que ESTE aparelho aceita de CPU/GPU.
# Uso no PC:  adb shell sh < tools/portal_check.sh
# Nó "sem acesso" é normal sem root; nada é escrito.
show() {
  for f in $2; do
    if [ -r "$f" ]; then echo "$1 | $f | $(cat "$f" 2>/dev/null)"
    else echo "$1 | $f | sem acesso ou inexistente"; fi
  done
}
echo "modelo | $(getprop ro.product.model 2>/dev/null) | $(uname -r)"
show soc_id "/sys/devices/soc0/soc_id"
show soc_revision "/sys/devices/soc0/revision"
show soc_feature_code "/sys/devices/soc0/feature_code"
show cpu_max_khz "/sys/devices/system/cpu/cpufreq/policy*/cpuinfo_max_freq"
show cpu_tabela_khz "/sys/devices/system/cpu/cpufreq/policy*/scaling_available_frequencies"
show cpu_boost_khz "/sys/devices/system/cpu/cpufreq/policy*/scaling_boost_frequencies"
show gpu_modelo "/sys/class/kgsl/kgsl-3d0/gpu_model"
show gpu_tabela_hz "/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies"
echo "leitura: prime 3187200 = tabela comum; 3360000 = tabela for Galaxy"
