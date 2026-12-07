/**
 * SMARTBUY AI - Customer Support Ticket Service
 * Routes support escalations to Spring Boot /api/complaints.
 */

const SupportApi = {
  async createEscalation(escalationData) {
    if (!escalationData || !escalationData.subject) throw new Error("Escalation subject is required.");
    if (!escalationData.description) throw new Error("Issue description is required.");

    return await CustomerService.createComplaint({
      orderId: escalationData.orderId || null,
      category: escalationData.category || "GENERAL",
      priority: escalationData.priority || "MEDIUM",
      title: escalationData.subject,
      description: escalationData.description
    });
  },

  async getTicketStatus(ticketId) {
    if (!ticketId) throw new Error("Complaint ID is required.");
    return await CustomerService.getComplaintById(ticketId);
  }
};

window.SupportApi = SupportApi;
