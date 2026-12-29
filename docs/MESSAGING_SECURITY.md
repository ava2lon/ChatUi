# Messaging security

Use the publishable key and user JWT only. Never ship service-role credentials. Existing direct writes to messages remain revoked. Receipt/reaction/settings tables are read-only to clients; mutations use auth.uid()-validated RPCs. Private Realtime topics require active membership. No E2EE is claimed; audited E2EE remains a separate milestone.
