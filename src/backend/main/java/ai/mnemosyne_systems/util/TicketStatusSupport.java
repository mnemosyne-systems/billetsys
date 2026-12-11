/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.util;

import ai.mnemosyne_systems.model.User;

public final class TicketStatusSupport {

    public static final String WAITING_FOR_EXTERNAL_FEEDBACK = "Waiting for External Feedback";
    public static final String IN_PROGRESS = "In Progress";

    private TicketStatusSupport() {
    }

    public static boolean seesInternalStatus(User viewer) {
        return AuthHelper.isSupport(viewer) || AuthHelper.isAdmin(viewer);
    }

    public static boolean isInternal(String status) {
        return status != null && WAITING_FOR_EXTERNAL_FEEDBACK.equalsIgnoreCase(status.trim());
    }

    /**
     * The status as the viewer may see it. Customers see "Waiting for External Feedback" as "In Progress"; timeline
     * events store statuses upper case, so the case of the input is kept.
     */
    public static String forViewer(String status, User viewer) {
        return seesInternalStatus(viewer) ? status : forCustomer(status);
    }

    public static String forCustomer(String status) {
        if (!isInternal(status)) {
            return status;
        }
        return status.trim().equals(status.trim().toUpperCase()) ? IN_PROGRESS.toUpperCase() : IN_PROGRESS;
    }
}
