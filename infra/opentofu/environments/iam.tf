data "aws_iam_policy_document" "ec2_assume_role" {
  statement {
    effect  = "Allow"
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "nat" {
  name               = "${local.name_prefix}-nat-ec2-role"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume_role.json

  tags = {
    Name = "${local.name_prefix}-nat-ec2-role"
  }
}

resource "aws_iam_role_policy_attachment" "nat_ssm" {
  role       = aws_iam_role.nat.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_instance_profile" "nat" {
  name = "${local.name_prefix}-nat-instance-profile"
  role = aws_iam_role.nat.name

  tags = {
    Name = "${local.name_prefix}-nat-instance-profile"
  }
}

resource "aws_iam_role" "k3s" {
  name               = "${local.name_prefix}-k3s-ec2-role"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume_role.json

  tags = {
    Name = "${local.name_prefix}-k3s-ec2-role"
  }
}

resource "aws_iam_role_policy_attachment" "k3s_ssm" {
  role       = aws_iam_role.k3s.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_instance_profile" "k3s" {
  name = "${local.name_prefix}-k3s-instance-profile"
  role = aws_iam_role.k3s.name

  tags = {
    Name = "${local.name_prefix}-k3s-instance-profile"
  }
}

data "aws_iam_policy_document" "k3s_ecr_pull" {
  statement {
    sid       = "GetEcrAuthorizationToken"
    effect    = "Allow"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid    = "PullFromDevelopmentRepository"
    effect = "Allow"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:GetDownloadUrlForLayer",
    ]
    resources = [for repository in values(aws_ecr_repository.application) : repository.arn]
  }
}

resource "aws_iam_policy" "k3s_ecr_pull" {
  name        = "${local.name_prefix}-k3s-ecr-pull"
  description = "Allow the k3s node to pull images from its ECR repository"
  policy      = data.aws_iam_policy_document.k3s_ecr_pull.json

  tags = {
    Name = "${local.name_prefix}-k3s-ecr-pull"
  }
}

resource "aws_iam_role_policy_attachment" "k3s_ecr_pull" {
  role       = aws_iam_role.k3s.name
  policy_arn = aws_iam_policy.k3s_ecr_pull.arn
}
