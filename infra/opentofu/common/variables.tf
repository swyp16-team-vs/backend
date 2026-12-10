# 공용 VPC 및 Internet Gateway에 필요한 입력과 공통 태그입니다.
variable "project_name" {
  type        = string
  description = "공용 AWS 리소스의 프로젝트 이름"
  default     = "swypvs"
}

variable "aws_region" {
  type        = string
  description = "공용 네트워크 AWS 리전"
  default     = "ap-northeast-2"
}

variable "vpc_cidr" {
  type        = string
  description = "DEV/PROD 공용 VPC IPv4 CIDR"
  validation {
    condition     = can(cidrnetmask(var.vpc_cidr))
    error_message = "vpc_cidr은 올바른 IPv4 CIDR이어야 합니다."
  }
}

locals {
  default_tags = {
    Project     = var.project_name
    Environment = "common"
    ManagedBy   = "OpenTofu"
  }
}

## oidc_provider 기존에 존재하는지 확인
variable "use_existing_github_oidc_provider" {
  description = "Whether to use an existing GitHub OIDC Provider"
  type        = bool
  default     = false
}