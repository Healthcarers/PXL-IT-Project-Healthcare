# ------------------------------------------------------------------------------
# Azure Portal Dashboards (Load/Scaling, Availability/Security, Compute/DB)
# ------------------------------------------------------------------------------
locals {
  dashboards = {
    load_scaling = {
      name         = "${var.project_name}-load-scaling-dashboard"
      hidden_title = "PXL Healthcare - 1. Load Testing, Scaling & Load Balancing"
      metric_tiles = [
        {
          x               = 0
          y               = 0
          title           = "1. Scaling - API Active Replicas (1 -> 5)"
          resource_id     = azurerm_container_app.api.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "Replicas"
          display_name    = "API Replicas (Max)"
          aggregationType = 3 # Maximum
        },
        {
          x               = 6
          y               = 0
          title           = "2. Scaling - Gateway Active Replicas (1 -> 3)"
          resource_id     = azurerm_container_app.web.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "Replicas"
          display_name    = "Gateway Replicas (Max)"
          aggregationType = 3 # Maximum
        },
        {
          x               = 0
          y               = 4
          title           = "3. Traffic - Gateway Incoming Web Requests (Total)"
          resource_id     = azurerm_container_app.web.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "Requests"
          display_name    = "Web Gateway Requests"
          aggregationType = 1 # Sum
        },
        {
          x               = 6
          y               = 4
          title           = "4. Traffic - API Internal Requests Processed (Total)"
          resource_id     = azurerm_container_app.api.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "Requests"
          display_name    = "API Requests"
          aggregationType = 1 # Sum
        },
        {
          x               = 0
          y               = 8
          title           = "5. Performance - API Response Time (Avg ms)"
          resource_id     = azurerm_application_insights.appinsights.id
          namespace       = "microsoft.insights/components"
          metric_name     = "requests/duration"
          display_name    = "Server Response Time (ms)"
          aggregationType = 4 # Average
        }
      ]
      log_tiles = [
        {
          x           = 6
          y           = 8
          col_span    = 6
          title       = "6. Load Balancing - API Requests per Replica"
          subtitle    = "Request distribution across active API instances"
          query       = "AppRequests | summarize Requests = count() by bin(TimeGenerated, 1m), cloud_RoleInstance | render timechart"
          chart_type  = "Line"
          y_axis_name = "Requests"
          y_axis_type = "long"
          split_by    = [{ name = "cloud_RoleInstance", type = "string" }]
        },
        {
          x           = 0
          y           = 12
          col_span    = 12
          title       = "7. Latency - API P95 Response Time (ms)"
          subtitle    = "95th percentile response time across API requests"
          query       = "AppRequests | summarize P95_ms = percentile(DurationMs, 95) by bin(TimeGenerated, 1m) | render timechart"
          chart_type  = "Line"
          y_axis_name = "P95_ms"
          y_axis_type = "real"
          split_by    = []
        }
      ]
    }
    availability_security = {
      name         = "${var.project_name}-availability-security-dashboard"
      hidden_title = "PXL Healthcare - 2. Availability, Security & Incidents"
      metric_tiles = [
        {
          x               = 0
          y               = 0
          title           = "1. Availability - Multi-Region Uptime (%)"
          resource_id     = azurerm_application_insights.appinsights.id
          namespace       = "microsoft.insights/components"
          metric_name     = "availabilityResults/availabilityPercentage"
          display_name    = "Availability (%)"
          aggregationType = 4 # Average
        },
        {
          x               = 6
          y               = 0
          title           = "2. Reliability - API Failed Requests (Count)"
          resource_id     = azurerm_application_insights.appinsights.id
          namespace       = "microsoft.insights/components"
          metric_name     = "requests/failed"
          display_name    = "Failed Requests"
          aggregationType = 7 # Count
        },
        {
          x               = 0
          y               = 4
          title           = "3. Stability - API Container Restarts (Count)"
          resource_id     = azurerm_container_app.api.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "RestartCount"
          display_name    = "API Restarts"
          aggregationType = 1 # Sum
        }
      ]
      log_tiles = [
        {
          x           = 6
          y           = 4
          col_span    = 6
          title       = "4. API Status Codes (AppRequests: 200 / 500 / 503)"
          subtitle    = "Spring Boot API HTTP responses and DB outage 503s"
          query       = "AppRequests | summarize Requests = count() by bin(TimeGenerated, 1m), StatusCode = tostring(ResultCode) | render columnchart"
          chart_type  = "StackedColumn"
          y_axis_name = "Requests"
          y_axis_type = "long"
          split_by    = [{ name = "StatusCode", type = "string" }]
        },
        {
          x           = 0
          y           = 8
          col_span    = 12
          title       = "5. Gateway Security - Nginx HTTP Status Codes (incl. 429 Rate Limits)"
          subtitle    = "Real-time status codes logged by pxl-healthcare-web (captures 429 DDoS blocks before API)"
          query       = "ContainerAppConsoleLogs_CL | where ContainerAppName_s == 'pxl-healthcare-web' | extend StatusCode = extract('HTTP/[0-9.]+\\\\x22 ([0-9]{3})', 1, Log_s) | where isnotempty(StatusCode) | summarize Requests = count() by bin(TimeGenerated, 1m), StatusCode | render columnchart"
          chart_type  = "StackedColumn"
          y_axis_name = "Requests"
          y_axis_type = "long"
          split_by    = [{ name = "StatusCode", type = "string" }]
        }
      ]
    }
    compute_database = {
      name         = "${var.project_name}-compute-database-dashboard"
      hidden_title = "PXL Healthcare - 3. Compute & Database Resources"
      metric_tiles = [
        {
          x               = 0
          y               = 0
          title           = "1. Compute - API CPU Usage (Avg Nanocores)"
          resource_id     = azurerm_container_app.api.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "UsageNanoCores"
          display_name    = "CPU Usage (Nanocores)"
          aggregationType = 4 # Average
        },
        {
          x               = 6
          y               = 0
          title           = "2. Compute - API Memory Working Set (Avg Bytes)"
          resource_id     = azurerm_container_app.api.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "WorkingSetBytes"
          display_name    = "Memory Working Set (Bytes)"
          aggregationType = 4 # Average
        },
        {
          x               = 0
          y               = 4
          title           = "3. PostgreSQL - CPU Percent (Avg)"
          resource_id     = azurerm_postgresql_flexible_server.db.id
          namespace       = "Microsoft.DBforPostgreSQL/flexibleServers"
          metric_name     = "cpu_percent"
          display_name    = "DB CPU (%)"
          aggregationType = 4 # Average
        },
        {
          x               = 6
          y               = 4
          title           = "4. PostgreSQL - Active Connections (Max)"
          resource_id     = azurerm_postgresql_flexible_server.db.id
          namespace       = "Microsoft.DBforPostgreSQL/flexibleServers"
          metric_name     = "active_connections"
          display_name    = "DB Active Connections"
          aggregationType = 3 # Maximum
        },
        {
          x               = 0
          y               = 8
          title           = "5. PostgreSQL - Storage Percent (Avg)"
          resource_id     = azurerm_postgresql_flexible_server.db.id
          namespace       = "Microsoft.DBforPostgreSQL/flexibleServers"
          metric_name     = "storage_percent"
          display_name    = "DB Storage (%)"
          aggregationType = 4 # Average
        },
        {
          x               = 6
          y               = 8
          title           = "6. PostgreSQL - Memory Percent (Avg)"
          resource_id     = azurerm_postgresql_flexible_server.db.id
          namespace       = "Microsoft.DBforPostgreSQL/flexibleServers"
          metric_name     = "memory_percent"
          display_name    = "DB Memory (%)"
          aggregationType = 4 # Average
        },
        {
          x               = 0
          y               = 12
          title           = "7. Compute - Gateway CPU Usage (Avg Nanocores)"
          resource_id     = azurerm_container_app.web.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "UsageNanoCores"
          display_name    = "Gateway CPU (Nanocores)"
          aggregationType = 4 # Average
        },
        {
          x               = 6
          y               = 12
          title           = "8. Compute - Gateway Memory Working Set (Avg Bytes)"
          resource_id     = azurerm_container_app.web.id
          namespace       = "Microsoft.App/containerApps"
          metric_name     = "WorkingSetBytes"
          display_name    = "Gateway Memory (Bytes)"
          aggregationType = 4 # Average
        }
      ]
      log_tiles = []
    }
  }
}

resource "azurerm_portal_dashboard" "dashboards" {
  for_each            = local.dashboards
  name                = each.value.name
  resource_group_name = azurerm_resource_group.rg.name
  location            = azurerm_resource_group.rg.location

  dashboard_properties = jsonencode({
    lenses = {
      "0" = {
        order = 0
        parts = merge(
          {
            for idx, tile in each.value.metric_tiles : "m-${idx}" => {
              position = {
                x       = tile.x
                y       = tile.y
                colSpan = 6
                rowSpan = 4
              }
              metadata = {
                inputs = [
                  {
                    name       = "options"
                    isOptional = true
                  },
                  {
                    name       = "sharedTimeRange"
                    isOptional = true
                  }
                ]
                type = "Extension/HubsExtension/PartType/MonitorChartPart"
                settings = {
                  content = {
                    options = {
                      chart = {
                        title = tile.title
                        metrics = [
                          {
                            resourceMetadata = {
                              id = tile.resource_id
                            }
                            name            = tile.metric_name
                            aggregationType = tile.aggregationType
                            namespace       = tile.namespace
                            metricVisualization = {
                              displayName = tile.display_name
                            }
                          }
                        ]
                        visualization = {
                          chartType = 2
                          legendVisualization = {
                            isVisible    = true
                            position     = 2
                            hideSubtitle = false
                          }
                          axisVisualization = {
                            x = {
                              isVisible = true
                              axisType  = 2
                            }
                            y = {
                              isVisible = true
                              axisType  = 1
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
          },
          {
            for idx, tile in each.value.log_tiles : "k-${idx}" => {
              position = {
                x       = tile.x
                y       = tile.y
                colSpan = tile.col_span
                rowSpan = 4
              }
              metadata = {
                type = "Extension/Microsoft_OperationsManagementSuite_Workspace/PartType/LogsDashboardPart"
                inputs = [
                  {
                    name  = "resourceTypeMode"
                    value = "workspace"
                  },
                  {
                    name = "ComponentId"
                    value = {
                      SubscriptionId = data.azurerm_client_config.current.subscription_id
                      ResourceGroup  = azurerm_resource_group.rg.name
                      Name           = azurerm_log_analytics_workspace.logs.name
                    }
                  },
                  {
                    name = "Scope"
                    value = {
                      ResourceIds = [azurerm_log_analytics_workspace.logs.id]
                    }
                  },
                  {
                    name  = "PartId"
                    value = "${each.key}-log-${idx}"
                  },
                  {
                    name  = "Version"
                    value = "2.0"
                  },
                  {
                    name  = "TimeRange"
                    value = "PT1H"
                  },
                  {
                    name  = "DashboardId"
                    value = ""
                  },
                  {
                    name = "DraftRequestParameters"
                    value = {
                      Query         = tile.query
                      SpecificChart = tile.chart_type
                    }
                  },
                  {
                    name  = "Query"
                    value = tile.query
                  },
                  {
                    name  = "ControlType"
                    value = "FrameControlChart"
                  },
                  {
                    name  = "SpecificChart"
                    value = tile.chart_type
                  },
                  {
                    name  = "PartTitle"
                    value = tile.title
                  },
                  {
                    name  = "PartSubTitle"
                    value = tile.subtitle
                  },
                  {
                    name = "Dimensions"
                    value = {
                      xAxis = {
                        name = "TimeGenerated"
                        type = "datetime"
                      }
                      yAxis = [
                        {
                          name = tile.y_axis_name
                          type = tile.y_axis_type
                        }
                      ]
                      splitBy     = tile.split_by
                      aggregation = "Sum"
                    }
                  },
                  {
                    name = "LegendOptions"
                    value = {
                      isEnabled = true
                      position  = "Bottom"
                    }
                  }
                ]
              }
            }
          }
        )
      }
    }
    metadata = {
      model = {
        timeRange = {
          value = {
            relative = {
              duration = 1
              timeUnit = 1
            }
          }
          type = "MsPortalFx.Composition.Configuration.ValueTypes.TimeRange"
        }
      }
    }
  })

  tags = merge(local.common_tags, {
    "hidden-title" = each.value.hidden_title
  })
}
