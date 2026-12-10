# 지정된 Canonical Ubuntu 24.04 amd64 AMI가 리전에서 사용 가능한지 조회합니다.
data "aws_ami" "ubuntu_2404_amd64" {
  owners      = [local.canonical_ami_owner_id]
  most_recent = false

  filter {
    name   = "image-id"
    values = [var.ubuntu_ami_id]
  }

  filter {
    name   = "name"
    values = ["ubuntu/images/hvm-ssd-gp3/ubuntu-noble-24.04-amd64-server-*"]
  }

  filter {
    name   = "architecture"
    values = ["x86_64"]
  }

  filter {
    name   = "root-device-type"
    values = ["ebs"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }

  filter {
    name   = "state"
    values = ["available"]
  }
}

# Public Subnet에서 NAT 및 Nginx 역할을 수행하는 EC2입니다.
# Source/Destination Check를 꺼야 다른 인스턴스의 트래픽을 전달할 수 있습니다.
resource "aws_instance" "nat" {
  ami                         = data.aws_ami.ubuntu_2404_amd64.id
  instance_type               = var.nat_instance_type
  subnet_id                   = aws_subnet.public.id
  vpc_security_group_ids      = [aws_security_group.nat.id]
  iam_instance_profile        = aws_iam_instance_profile.nat.name
  associate_public_ip_address = false
  source_dest_check           = false
  # User Data 변경 시 인스턴스 재생성 하지 않는 것으로 nginx 재시작 방지
  user_data_replace_on_change = false

  # EIP 할당 이후 Public ip 활성화 되어 있어 충돌 발생 방지
  lifecycle {
    ignore_changes = [
      associate_public_ip_address
    ]
  }

  user_data = join("\n", [
    templatefile("${path.module}/../../scripts/nat-init.sh", {
      private_subnet_cidr = var.private_subnet_cidr
    }),
    local.ssm_agent_user_data,
  ])

  root_block_device {
    volume_type           = "gp3"
    volume_size           = 10
    encrypted             = true
    delete_on_termination = true
  }

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  tags = {
    Name = "${local.name_prefix}-nat-nginx"
    Role = "nat-nginx"
  }

  depends_on = [
    aws_iam_role_policy_attachment.nat_ssm,
    aws_route_table_association.public,
  ]
}

# Private Subnet에 배치하며 Public IP 없이 NAT 경로를 사용하는 k3s Node입니다.
resource "aws_instance" "k3s" {
  ami                         = data.aws_ami.ubuntu_2404_amd64.id
  instance_type               = var.k3s_instance_type
  subnet_id                   = aws_subnet.private.id
  vpc_security_group_ids      = [aws_security_group.k3s.id]
  iam_instance_profile        = aws_iam_instance_profile.k3s.name
  associate_public_ip_address = false
  user_data                   = local.ssm_agent_user_data

  root_block_device {
    volume_type           = "gp3"
    volume_size           = 30
    encrypted             = true
    delete_on_termination = true
  }

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
  }

  tags = {
    Name = "${local.name_prefix}-k3s-node"
    Role = "k3s-node"
  }

  depends_on = [
    aws_iam_role_policy_attachment.k3s_ecr_pull,
    aws_iam_role_policy_attachment.k3s_ssm,
    aws_route.private_nat,
  ]
}

# NAT Instance가 외부 통신과 DNS Origin 주소로 사용할 고정 공인 IP입니다.
resource "aws_eip" "nat" {
  domain = "vpc"

  tags = {
    Name = "${local.name_prefix}-nat-eip"
    Role = "nat-nginx"
  }
}

resource "aws_eip_association" "nat" {
  allocation_id = aws_eip.nat.id
  instance_id   = aws_instance.nat.id
}
