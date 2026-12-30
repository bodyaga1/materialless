"""Narrow compatibility for libraries that look up an Elyx hook owner.

materialless runs both plugin formats through the unified Python engine.
Its Java pluginInstances map is published after on_plugin_load returns;
only the loading owner requires this temporary fallback. Do not expose
the real engine, pending installations, or a mutable instance registry.
"""


class _LoadingHookOwners:
    __slots__ = ()

    def get(self, plugin_id, default=None):
        from extera_utils.plugin_loader import _compat_elyx_hook_owner

        return _compat_elyx_hook_owner(plugin_id, default)


class _CompatibilityEngine:
    __slots__ = ()
    plugins_instances = _LoadingHookOwners()


class ElyxEngine:
    instance = _CompatibilityEngine()


__all__ = ("ElyxEngine",)
