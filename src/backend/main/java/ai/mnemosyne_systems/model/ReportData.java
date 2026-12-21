/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.model;

import java.util.List;
import java.util.Map;

public class ReportData {
    public int totalTickets;
    public Map<String, Long> ticketsByStatus;
    public Map<String, Long> ticketsByCategory;
    public Map<String, Long> ticketsByCompany;
    public Map<String, Long> ticketsOverTime;
    public Map<String, TimeStat> firstResponseTimeStats;
    public Map<String, TimeStat> resolutionTimeStats;
    public Map<String, PickupTimeStat> pickupTimeStats;
    public Map<String, List<HistogramTicket>> resolutionHistogram;
    /** Moves between support tiers. Both are null in reports for customers. */
    public Map<String, Long> escalations;
    public Map<String, TimeStat> escalationTimeStats;
}
