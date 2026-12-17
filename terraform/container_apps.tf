# ------------------------------------------------------------------------------
# Container Apps Environment, Internal API & Public Nginx Web Gateway
# ------------------------------------------------------------------------------
resource "azurerm_container_app_environment" "env" {
  name                       = "${var.project_name}-cae"
  location                   = azurerm_resource_group.rg.location
  resource_group_name        = azurerm_resource_group.rg.name
  infrastructure_subnet_id   = azurerm_subnet.aca_subnet.id
  log_analytics_workspace_id = azurerm_log_analytics_workspace.logs.id
  logs_destination           = "log-analytics"

  # Standard Consumption Workload Profiles environment ($0 VNet/cluster fee + serverless free grant,
  # unlocking internal service discovery for external_enabled=false and Key Vault secret refs).
  workload_profile {
    name                  = "Consumption"
    workload_profile_type = "Consumption"
  }

  tags = local.common_tags
}

# ------------------------------------------------------------------------------
# Tier 1 (Internal): Spring Boot Healthcare API + Auto-Scaling
# ------------------------------------------------------------------------------
resource "azurerm_container_app" "api" {
  name                         = local.api_app_name
  container_app_environment_id = azurerm_container_app_environment.env.id
  resource_group_name          = azurerm_resource_group.rg.name
  revision_mode                = "Single"
  workload_profile_name        = "Consumption"

  identity {
    type         = "UserAssigned"
    identity_ids = [azurerm_user_assigned_identity.api_identity.id]
  }

  secret {
    name                = "db-password"
    key_vault_secret_id = azurerm_key_vault_secret.db_password.versionless_id
    identity            = azurerm_user_assigned_identity.api_identity.id
  }

  secret {
    name                = "jwt-secret"
    key_vault_secret_id = azurerm_key_vault_secret.jwt_secret.versionless_id
    identity            = azurerm_user_assigned_identity.api_identity.id
  }

  secret {
    name                = "appinsights-connection-string"
    key_vault_secret_id = azurerm_key_vault_secret.appinsights_connection_string.versionless_id
    identity            = azurerm_user_assigned_identity.api_identity.id
  }

  dynamic "secret" {
    for_each = !var.use_acr && var.registry_password_secret != "" ? [1] : []
    content {
      name  = "registry-password"
      value = var.registry_password_secret
    }
  }

  dynamic "registry" {
    for_each = local.effective_registry_server != "" ? [1] : []
    content {
      server               = local.effective_registry_server
      identity             = var.use_acr ? azurerm_user_assigned_identity.api_identity.id : null
      username             = var.use_acr ? null : var.registry_username
      password_secret_name = !var.use_acr && var.registry_password_secret != "" ? "registry-password" : null
    }
  }

  # Internal-only ingress: reachable only via the Nginx Web Gateway
  ingress {
    external_enabled = false
    target_port      = 8090
    transport        = "auto"

    traffic_weight {
      percentage      = 100
      latest_revision = true
    }
  }

  template {
    min_replicas = var.api_min_replicas
    max_replicas = var.api_max_replicas

    http_scale_rule {
      name                = "http-concurrency-rule"
      concurrent_requests = tostring(var.api_scale_concurrent_requests)
    }

    container {
      name   = "api"
      image  = local.effective_api_image
      cpu    = 0.5
      memory = "1Gi"

      env {
        name  = "PORT"
        value = "8090"
      }

      env {
        name  = "HTTP_PORT"
        value = "8090"
      }

      env {
        name  = "SPRING_DATASOURCE_URL"
        value = "jdbc:postgresql://${azurerm_postgresql_flexible_server.db.fqdn}:5432/${var.db_name}?sslmode=require"
      }

      env {
        name  = "SPRING_DATASOURCE_USERNAME"
        value = var.db_user
      }

      env {
        name        = "DB_PASSWORD"
        secret_name = "db-password"
      }

      env {
        name        = "SECURITY_JWT_SECRET"
        secret_name = "jwt-secret"
      }

      env {
        name        = "APPLICATIONINSIGHTS_CONNECTION_STRING"
        secret_name = "appinsights-connection-string"
      }

      # Suppress 40Hz internal @Scheduled waveform ticks from App Insights Requests telemetry
      env {
        name  = "APPLICATIONINSIGHTS_INSTRUMENTATION_SPRING_SCHEDULING_ENABLED"
        value = "false"
      }
  
      env {
        name  = "APP_COOKIE_SECURE"
        value = "true"
      }

      # Prevent SQL log flooding during load tests & stay under PostgreSQL B1ms connection limit
      env {
        name  = "SPRING_JPA_SHOW_SQL"
        value = "false"
      }

      env {
        name  = "SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE"
        value = "5"
      }

      env {
        name  = "SERVER_FORWARD_HEADERS_STRATEGY"
        value = "framework"
      }

      startup_probe {
        port                    = 8090
        transport               = "TCP"
        initial_delay           = 10
        interval_seconds        = 5
        failure_count_threshold = 18
      }

      readiness_probe {
        port                    = 8090
        transport               = "HTTP"
        path                    = "/api/channels"
        initial_delay           = 15
        interval_seconds        = 10
        failure_count_threshold = 6
      }

      liveness_probe {
        port                    = 8090
        transport               = "HTTP"
        path                    = "/api/channels"
        initial_delay           = 30
        interval_seconds        = 15
        failure_count_threshold = 4
      }
    }
  }

  tags = local.common_tags

  depends_on = [
    azurerm_role_assignment.api_secrets_user,
    azurerm_role_assignment.api_acr_pull,
    azurerm_key_vault_secret.db_password,
    azurerm_key_vault_secret.jwt_secret,
    azurerm_key_vault_secret.appinsights_connection_string,
    azurerm_nat_gateway_public_ip_association.nat_ip_assoc,
    azurerm_subnet_nat_gateway_association.aca_nat,
    azurerm_postgresql_flexible_server_firewall_rule.allow_container_app_env,
  ]
}

# ------------------------------------------------------------------------------
# Tier 2 (Public Edge): Nginx L7 Rate-Limiting Gateway & Vue 3 Frontend
# ------------------------------------------------------------------------------
resource "azurerm_container_app" "web" {
  name                         = local.web_app_name
  container_app_environment_id = azurerm_container_app_environment.env.id
  resource_group_name          = azurerm_resource_group.rg.name
  revision_mode                = "Single"
  workload_profile_name        = "Consumption"

  identity {
    type         = "UserAssigned"
    identity_ids = [azurerm_user_assigned_identity.web_identity.id]
  }

  dynamic "secret" {
    for_each = !var.use_acr && var.registry_password_secret != "" ? [1] : []
    content {
      name  = "registry-password"
      value = var.registry_password_secret
    }
  }

  dynamic "registry" {
    for_each = local.effective_registry_server != "" ? [1] : []
    content {
      server               = local.effective_registry_server
      identity             = var.use_acr ? azurerm_user_assigned_identity.web_identity.id : null
      username             = var.use_acr ? null : var.registry_username
      password_secret_name = !var.use_acr && var.registry_password_secret != "" ? "registry-password" : null
    }
  }

  ingress {
    external_enabled = true
    target_port      = 8080
    transport        = "auto"

    traffic_weight {
      percentage      = 100
      latest_revision = true
    }
  }

  template {
    min_replicas = var.web_min_replicas
    max_replicas = var.web_max_replicas

    http_scale_rule {
      name                = "web-concurrency-rule"
      concurrent_requests = tostring(var.web_scale_concurrent_requests)
    }

    container {
      name   = "web"
      image  = local.effective_web_image
      cpu    = 0.25
      memory = "0.5Gi"

      env {
        name  = "API_UPSTREAM"
        value = "https://${azurerm_container_app.api.ingress[0].fqdn}"
      }

      env {
        name  = "WS_BASE_URL"
        value = "wss://${local.web_fqdn}/ws"
      }

      env {
        name  = "AUTH_RATE_LIMIT"
        value = var.nginx_auth_rate_limit
      }

      env {
        name  = "AUTH_BURST"
        value = tostring(var.nginx_auth_burst)
      }

      env {
        name  = "API_RATE_LIMIT"
        value = var.nginx_api_rate_limit
      }

      env {
        name  = "API_BURST"
        value = tostring(var.nginx_api_burst)
      }

      env {
        name  = "MAX_CONNS_PER_IP"
        value = tostring(var.nginx_max_conns_per_ip)
      }

      startup_probe {
        port                    = 8080
        transport               = "HTTP"
        path                    = "/healthz"
        initial_delay           = 2
        interval_seconds        = 5
        failure_count_threshold = 6
      }

      readiness_probe {
        port                    = 8080
        transport               = "HTTP"
        path                    = "/healthz"
        initial_delay           = 2
        interval_seconds        = 10
        failure_count_threshold = 3
      }

      liveness_probe {
        port                    = 8080
        transport               = "HTTP"
        path                    = "/healthz"
        initial_delay           = 10
        interval_seconds        = 15
        failure_count_threshold = 3
      }
    }
  }

  tags = local.common_tags

  depends_on = [
    azurerm_role_assignment.web_acr_pull,
  ]
}
