package ua.nure.leaktrack.service;

public final class DomainValues {
    private DomainValues() { }
    public enum AccountStatus { ACTIVE, DISABLED }
    public enum DeviceStatus { ACTIVE, INACTIVE }
    public enum WorkOrderStatus { ASSIGNED, IN_PROGRESS, COMPLETED }
    public enum SubscriptionStatus { ACTIVE, CANCELLED }
    public enum PlanName {
        @com.fasterxml.jackson.annotation.JsonProperty("Basic") BASIC,
        @com.fasterxml.jackson.annotation.JsonProperty("Extended") EXTENDED;
        public String databaseValue() { return this == BASIC ? "Basic" : "Extended"; }
    }
    public enum RuleParameter { LEAK_SIGNAL, HUMIDITY, WATER_LEVEL, FLOW_RATE }
    public enum RuleOperator { GT, GE, LT, LE, EQ, NE }
}