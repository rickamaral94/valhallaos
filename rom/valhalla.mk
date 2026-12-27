# Valhalla OS on top of lineage_odin2portal.
#
# Gate (docs/root-controlado.md): this image can only be built after the backup
# was verified AND the official AYN stock package with its restore procedure is
# in hand. Whoever builds declares it:  export VALHALLA_RESTORE_CONFIRMED=true
ifneq ($(VALHALLA_RESTORE_CONFIRMED),true)
$(error Valhalla OS: confirme o backup e o firmware stock da AYN antes de compilar. Veja vendor/valhalla/rom/README.md)
endif

PRODUCT_PACKAGES += \
    valhallad \
    valhalla-input \
    ValhallaLauncher \
    org.valhallaos.supervisor.xml
