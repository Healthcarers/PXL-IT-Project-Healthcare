terraform {
  required_version = ">= 1.5.0"
  required_providers {
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "~> 5.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }
}

provider "azurerm" {
  features {
    resource_group {
      prevent_deletion_if_contains_resources = false
    }
  }
}

data "azurerm_client_config" "current" {}

locals {
  common_tags = {
    Project   = var.project_name
    ManagedBy = "Terraform"
  }

  api_app_name = "${var.project_name}-api"
  web_app_name = "${var.project_name}-web"
  web_fqdn     = "${local.web_app_name}.${azurerm_container_app_environment.env.default_domain}"

  effective_jwt_secret = (
    var.jwt_secret != "" ? var.jwt_secret : random_bytes.jwt_secret.base64
  )

  effective_registry_server = (
    var.use_acr ? azurerm_container_registry.acr[0].login_server : var.registry_server
  )

  effective_api_image = (
    var.api_image != ""
    ? var.api_image
    : (var.use_acr ? "${azurerm_container_registry.acr[0].login_server}/healthcare-api:${var.image_tag}" : "")
  )

  effective_web_image = (
    var.web_image != ""
    ? var.web_image
    : (var.use_acr ? "${azurerm_container_registry.acr[0].login_server}/healthcare-web:${var.image_tag}" : "")
  )
}

# ------------------------------------------------------------------------------
# Common & Resource Group
# ------------------------------------------------------------------------------
resource "random_string" "suffix" {
  length  = 5
  special = false
  upper   = false
}

resource "random_bytes" "jwt_secret" {
  length = 32
}

resource "azurerm_resource_group" "rg" {
  name     = "${var.project_name}-rg"
  location = var.location
  tags     = local.common_tags
}
