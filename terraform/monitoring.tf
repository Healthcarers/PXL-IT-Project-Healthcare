# ------------------------------------------------------------------------------
# Monitoring & Alerting (Log Analytics, Application Insights, Metric Alerts)
# ------------------------------------------------------------------------------
resource "azurerm_log_analytics_workspace" "logs" {
  name                = "${var.project_name}-log"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  sku                 = "PerGB2018"
  retention_in_days   = 30
  daily_quota_gb      = 0.5 # Hard cap protects Student credit during burst/DDoS tests
  tags                = local.common_tags
}

resource "azurerm_application_insights" "appinsights" {
  name                = "${var.project_name}-ai"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  workspace_id        = azurerm_log_analytics_workspace.logs.id
  application_type    = "java"
  tags                = local.common_tags
}

resource "azurerm_monitor_diagnostic_setting" "db_diagnostics" {
  name                       = "${var.project_name}-db-diagnostics"
  target_resource_id         = azurerm_postgresql_flexible_server.db.id
  log_analytics_workspace_id = azurerm_log_analytics_workspace.logs.id

  enabled_log {
    category_group = "allLogs"
  }

  enabled_metric {
    category = "AllMetrics"
  }
}

resource "azurerm_monitor_action_group" "email_alerts" {
  name                = "${var.project_name}-alerts"
  resource_group_name = azurerm_resource_group.rg.name
  short_name          = "pxlhealth"

  email_receiver {
    name          = "TeamAlert"
    email_address = var.alert_email
  }

  tags = local.common_tags
}

locals {
  metric_alerts = {
    "db-cpu-high" = {
      scope            = azurerm_postgresql_flexible_server.db.id
      description      = "Triggers when average PostgreSQL CPU percent exceeds 80%"
      severity         = 2
      frequency        = "PT1M"
      window_size      = "PT5M"
      metric_namespace = "Microsoft.DBforPostgreSQL/flexibleServers"
      metric_name      = "cpu_percent"
      aggregation      = "Average"
      operator         = "GreaterThan"
      threshold        = 80
    }
    "db-storage-high" = {
      scope            = azurerm_postgresql_flexible_server.db.id
      description      = "Triggers when average PostgreSQL allocated storage exceeds 80%"
      severity         = 2
      frequency        = "PT5M"
      window_size      = "PT15M"
      metric_namespace = "Microsoft.DBforPostgreSQL/flexibleServers"
      metric_name      = "storage_percent"
      aggregation      = "Average"
      operator         = "GreaterThan"
      threshold        = 80
    }
    "db-connections-high" = {
      scope            = azurerm_postgresql_flexible_server.db.id
      description      = "Triggers when PostgreSQL active connections exceed 35"
      severity         = 2
      frequency        = "PT1M"
      window_size      = "PT5M"
      metric_namespace = "Microsoft.DBforPostgreSQL/flexibleServers"
      metric_name      = "active_connections"
      aggregation      = "Maximum"
      operator         = "GreaterThan"
      threshold        = 35
    }
    "web-high-requests" = {
      scope            = azurerm_container_app.web.id
      description      = "Triggers when public Nginx Web Gateway receives a traffic or DDoS spike"
      severity         = 2
      frequency        = "PT1M"
      window_size      = "PT5M"
      metric_namespace = "Microsoft.App/containerApps"
      metric_name      = "Requests"
      aggregation      = "Total"
      operator         = "GreaterThan"
      threshold        = 500
    }
    "api-high-requests" = {
      scope            = azurerm_container_app.api.id
      description      = "Triggers when internal API Container App request volume exceeds threshold"
      severity         = 2
      frequency        = "PT1M"
      window_size      = "PT5M"
      metric_namespace = "Microsoft.App/containerApps"
      metric_name      = "Requests"
      aggregation      = "Total"
      operator         = "GreaterThan"
      threshold        = 100
    }
    "api-auto-scaled" = {
      scope            = azurerm_container_app.api.id
      description      = "Triggers when API Container App auto-scales above 1 replica"
      severity         = 3
      frequency        = "PT1M"
      window_size      = "PT5M"
      metric_namespace = "Microsoft.App/containerApps"
      metric_name      = "Replicas"
      aggregation      = "Maximum"
      operator         = "GreaterThan"
      threshold        = 1
    }
    "api-restarts" = {
      scope            = azurerm_container_app.api.id
      description      = "Triggers when an API container replica restarts unexpectedly"
      severity         = 1
      frequency        = "PT1M"
      window_size      = "PT5M"
      metric_namespace = "Microsoft.App/containerApps"
      metric_name      = "RestartCount"
      aggregation      = "Total"
      operator         = "GreaterThan"
      threshold        = 0
    }
  }
}

resource "azurerm_monitor_metric_alert" "alerts" {
  for_each = local.metric_alerts

  name                = "${var.project_name}-${each.key}"
  resource_group_name = azurerm_resource_group.rg.name
  scopes              = [each.value.scope]
  description         = each.value.description
  severity            = each.value.severity
  frequency           = each.value.frequency
  window_size         = each.value.window_size

  criteria {
    metric_namespace = each.value.metric_namespace
    metric_name      = each.value.metric_name
    aggregation      = each.value.aggregation
    operator         = each.value.operator
    threshold        = each.value.threshold
  }

  action {
    action_group_id = azurerm_monitor_action_group.email_alerts.id
  }

  tags = local.common_tags
}

resource "azurerm_monitor_metric_alert" "availability_failed" {
  name                = "${var.project_name}-availability-down"
  resource_group_name = azurerm_resource_group.rg.name
  scopes = [
    azurerm_application_insights_standard_web_test.api_availability.id,
    azurerm_application_insights.appinsights.id,
  ]
  description = "Triggers when 2 or more Azure geo-locations fail the /api/health HTTPS availability probe"
  severity    = 1
  frequency   = "PT5M"
  window_size = "PT15M"

  application_insights_web_test_location_availability_criteria {
    web_test_id           = azurerm_application_insights_standard_web_test.api_availability.id
    component_id          = azurerm_application_insights.appinsights.id
    failed_location_count = 2
  }

  action {
    action_group_id = azurerm_monitor_action_group.email_alerts.id
  }

  tags = local.common_tags
}

resource "azurerm_consumption_budget_resource_group" "student_budget" {
  count             = var.enable_budget_alert ? 1 : 0
  name              = "${var.project_name}-budget"
  resource_group_id = azurerm_resource_group.rg.id
  amount            = var.monthly_budget_amount
  time_grain        = "Monthly"

  time_period {
    start_date = "${formatdate("YYYY-MM", timestamp())}-01T00:00:00Z"
  }

  notification {
    enabled        = true
    threshold      = 50
    operator       = "GreaterThan"
    threshold_type = "Actual"
    contact_emails = [var.alert_email]
  }

  notification {
    enabled        = true
    threshold      = 85
    operator       = "GreaterThan"
    threshold_type = "Actual"
    contact_emails = [var.alert_email]
  }

  lifecycle {
    ignore_changes = [time_period]
  }
}

# ------------------------------------------------------------------------------
# Availability Ping Test & Presentation Monitoring Dashboard
# ------------------------------------------------------------------------------
resource "azurerm_application_insights_standard_web_test" "api_availability" {
  name                    = "${var.project_name}-availability"
  resource_group_name     = azurerm_resource_group.rg.name
  location                = azurerm_application_insights.appinsights.location
  application_insights_id = azurerm_application_insights.appinsights.id
  frequency               = var.availability_test_frequency
  timeout                 = 30
  enabled                 = true
  retry_enabled           = true
  geo_locations           = ["emea-nl-ams-azr", "emea-gb-db3-azr", "us-tx-sn1-azr"]

  request {
    url       = "https://${azurerm_container_app.web.ingress[0].fqdn}/api/health"
    http_verb = "GET"
  }

  validation_rules {
    expected_status_code        = 200
    ignore_status_code          = false
    ssl_check_enabled           = true
    ssl_cert_remaining_lifetime = 7
  }

  tags = merge(local.common_tags, {
    "hidden-link:${azurerm_application_insights.appinsights.id}" = "Resource"
  })

  lifecycle {
    ignore_changes = [tags]
  }
}

# Grant teammates read-only Monitoring Reader access to view the shared Azure Portal Dashboard & metrics
resource "azurerm_role_assignment" "team_monitoring_reader" {
  for_each             = toset(var.team_monitoring_reader_object_ids)
  scope                = azurerm_resource_group.rg.id
  role_definition_name = "Monitoring Reader"
  principal_id         = each.value
  principal_type       = "User"
}
