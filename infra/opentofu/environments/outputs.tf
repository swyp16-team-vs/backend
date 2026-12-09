output "vpc_id" {
  description = "개발 VPC ID"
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

output "ecr_repository_url" {
  description = "개발 컨테이너 이미지를 Push할 ECR Repository URL"
  value       = aws_ecr_repository.application.repository_url
}

output "local_workspace" {
  description = "이 Local State가 속한 OpenTofu Workspace"
  value       = terraform.workspace
}
