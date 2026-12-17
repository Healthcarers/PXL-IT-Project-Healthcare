# ------------------------------------------------------------------------------
# Database: Azure PostgreSQL Flexible Server
# ------------------------------------------------------------------------------
resource "azurerm_postgresql_flexible_server" "db" {
  name                   = "${var.project_name}-db-${random_string.suffix.result}"
  resource_group_name    = azurerm_resource_group.rg.name
  location               = var.db_location
  version                = "16"
  administrator_login    = var.db_user
  administrator_password = var.db_password

  # Cheapest burstable tier: 1 vCore, 2 GB RAM (~$0.017/hr, $0/hr when destroyed)
  sku_name = "B_Standard_B1ms"

  # Minimum storage (32 GB) & disable auto-grow to prevent surprise costs
  storage_mb        = 32768
  auto_grow_enabled = false

  lifecycle {
    ignore_changes = [zone]
  }

  # Minimum backup retention (included free)
  backup_retention_days        = 7
  geo_redundant_backup_enabled = false

  # Public access restricted by firewall rules
  public_network_access_enabled = true

  tags = local.common_tags
}

resource "azurerm_postgresql_flexible_server_database" "appdb" {
  name      = var.db_name
  server_id = azurerm_postgresql_flexible_server.db.id
  charset   = "UTF8"
  collation = "en_US.utf8"
}

# Allow ONLY our VNet NAT Gateway's dedicated static outbound Public IP to connect over SSL
# (blocks both the public internet and all other Azure tenants/subscriptions)
resource "azurerm_postgresql_flexible_server_firewall_rule" "allow_container_app_env" {
  name             = "allow-container-app-env"
  server_id        = azurerm_postgresql_flexible_server.db.id
  start_ip_address = azurerm_public_ip.nat_ip.ip_address
  end_ip_address   = azurerm_public_ip.nat_ip.ip_address
}

# Optional developer IP whitelist rules
resource "azurerm_postgresql_flexible_server_firewall_rule" "allowed_ips" {
  for_each         = var.allowed_ip_addresses
  name             = each.key
  server_id        = azurerm_postgresql_flexible_server.db.id
  start_ip_address = each.value
  end_ip_address   = each.value
}
