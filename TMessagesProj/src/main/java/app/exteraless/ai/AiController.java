package app.exteraless.ai;

import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import app.exteraless.ai.data.Role;
import app.exteraless.ai.data.Service;
import app.exteraless.ai.data.Suggestions;

public final class AiController {

    private AiController() {
    }

    public static boolean canUseAI() {
        Service service = AiConfig.getSelectedService();
        return service != null && !TextUtils.isEmpty(service.getKey())
                && !TextUtils.isEmpty(Service.normalizeUrl(service.getUrl())) && !TextUtils.isEmpty(service.getModel());
    }

    public static Service getSelected() {
        return AiConfig.getSelectedService();
    }

    public static void saveService(Service service) {
        if (service == null) {
            return;
        }
        ArrayList<Service> services = AiConfig.getServices();
        boolean replaced = false;
        for (int a = 0; a < services.size(); a++) {
            if (Objects.equals(services.get(a).getId(), service.getId())) {
                services.set(a, service);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            services.add(service);
        }
        AiConfig.saveServices(services);
        AiConfig.setSelectedServices(service);
    }

    public static void removeService(Service service) {
        if (service == null) {
            return;
        }
        ArrayList<Service> services = AiConfig.getServices();
        String serviceId = service.getId();
        String selectedId = AiConfig.getSelectedService(services).getId();
        if (!services.removeIf(item -> Objects.equals(item.getId(), serviceId))) {
            return;
        }
        AiConfig.saveServices(services);
        if (services.isEmpty()) {
            AiConfig.clearSelectedService();
        } else if (Objects.equals(serviceId, selectedId)) {
            AiConfig.setSelectedServices(services.get(0));
        }
    }

    public static List<Role> getSuggestedRoles() {
        ArrayList<Role> roles = new ArrayList<>();
        for (Suggestions suggestion : Suggestions.values()) {
            roles.add(suggestion.getRole());
        }
        return roles;
    }

    public static List<Role> getAllRoles() {
        ArrayList<Role> roles = new ArrayList<>(getSuggestedRoles());
        roles.addAll(AiConfig.getRoles());
        return roles;
    }

    public static Role getSelectedRole() {
        List<Role> roles = getAllRoles();
        String selected = AiConfig.getSelectedRole();
        for (Role role : roles) {
            if (TextUtils.equals(role.getName(), selected)) {
                return role;
            }
        }
        return Suggestions.ASSISTANT.getRole();
    }

    public static boolean addRole(Role role) {
        return saveRole(null, role);
    }

    public static boolean replaceRole(Role from, Role to) {
        return from != null && saveRole(from, to);
    }

    private static boolean saveRole(Role from, Role to) {
        if (to == null || TextUtils.isEmpty(to.getName()) || Suggestions.isReserved(to.getName())) {
            return false;
        }
        ArrayList<Role> roles = AiConfig.getRoles();
        int index = from == null ? -1 : roles.indexOf(from);
        if (from != null && index < 0) {
            return false;
        }
        int existing = roles.indexOf(to);
        if (existing >= 0 && existing != index) {
            return false;
        }
        if (from == null) {
            roles.add(to);
        } else {
            roles.set(index, to);
        }
        if (from != null && from.isSelected()) {
            AiConfig.saveRoles(roles, to.getName());
        } else {
            AiConfig.saveRoles(roles);
        }
        return true;
    }

    public static void removeRole(Role role) {
        if (role == null) {
            return;
        }
        ArrayList<Role> roles = AiConfig.getRoles();
        if (!roles.remove(role)) {
            return;
        }
        if (role.isSelected()) {
            AiConfig.saveRoles(roles, Suggestions.ASSISTANT.getRole().getName());
        } else {
            AiConfig.saveRoles(roles);
        }
    }
}
