output "vpc_id" {
  description = "공유 VPC ID"
  value       = data.terraform_remote_state.common.outputs.vpc_id
}

output "public_subnet_id" {
  description = "NAT/Nginx EC2의 Public Subnet ID"
  value       = aws_subnet.public.id
}

output "private_subnet_id" {
  description = "k3s EC2의 Private Subnet ID"
  value       = aws_subnet.private.id
}

output "nat_instance_id" {
  description = "NAT/Nginx EC2 Instance ID"
  value       = aws_instance.nat.id
}

output "k3s_instance_id" {
  description = "k3s EC2 Instance ID"
  value       = aws_instance.k3s.id
}

output "nat_elastic_ip" {
  description = "Cloudflare 콘솔에서 DNS Origin으로 사용할 NAT/Nginx Elastic IP"
  value       = aws_eip.nat.public_ip
}

output "ecr_repository_urls" {
  description = "PROD Frontend 및 Backend 이미지를 Push할 ECR Repository URL"
  value       = { for name, repository in aws_ecr_repository.application : name => repository.repository_url }
}

output "local_workspace" {
  description = "이 Local State가 속한 OpenTofu Workspace"
  value       = terraform.workspace
}

output "rds_identifier" {
  description = "PROD RDS DB instance identifier"
  value       = aws_db_instance.mysql.identifier
}

output "rds_endpoint" {
  description = "PROD RDS connection endpoint including port"
  value       = aws_db_instance.mysql.endpoint
}

output "rds_address" {
  description = "PROD RDS DNS address"
  value       = aws_db_instance.mysql.address
}

output "rds_port" {
  description = "PROD RDS MySQL port"
  value       = aws_db_instance.mysql.port
}

output "rds_db_name" {
  description = "PROD RDS database name"
  value       = aws_db_instance.mysql.db_name
}

output "rds_log_group_name" {
  description = "PROD RDS error log group name"
  value       = aws_cloudwatch_log_group.rds_error.name
}
/*
output "mysql_ssm_parameter_names" {
  description = "MySQL 인증정보 Parameter Store 경로"
  value       = { for key, parameter in aws_ssm_parameter.mysql_credentials : key => parameter.name }
}

output "mysql_ssm_parameter_arns" {
  description = "MySQL 인증정보 Parameter Store ARN"
  value       = { for key, parameter in aws_ssm_parameter.mysql_credentials : key => parameter.arn }
}
*/

# github_actions_ci/cd_role
output "github_actions_cicd_role_arns" {
  description = "GitHub Actions CI/CD IAM Role ARN"

  value = {
    for key, role in aws_iam_role.github_actions_cicd :
    key => role.arn
  }
}
