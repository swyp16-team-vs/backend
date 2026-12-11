# Environments Root Module이 Local Remote State로 참조할 공용 네트워크 정보입니다.
output "vpc_id" {
  description = "공용 VPC ID"
  value       = aws_vpc.main.id
}
output "vpc_cidr" {
  description = "공용 VPC CIDR"
  value       = aws_vpc.main.cidr_block
}

# Environments Root Module에서 Public Route에 연결할 IGW 식별자입니다.
output "internet_gateway_id" {
  description = "공용 Internet Gateway ID"
  value       = aws_internet_gateway.main.id
}

# Environments가 Common과 동일한 Provider 설정을 사용하는지 검증할 값입니다.
output "aws_region" {
  description = "공용 리전"
  value       = var.aws_region
}

# Environments가 동일 프로젝트 리소스를 구성하는지 검증할 값입니다.
output "project_name" {
  description = "프로젝트 이름"
  value       = var.project_name
}

# Environments의 CloudWatch Alarm이 공통 장애 알림 Topic을 사용합니다.
output "infra_alerts_topic_arn" {
  description = "인프라 CloudWatch Alarm 알림용 SNS Topic ARN"
  value       = aws_sns_topic.infra_alerts.arn
}

##github_oidc_provider_arn
output "github_oidc_provider_arn" {
  value = local.github_oidc_provider_arn
}
