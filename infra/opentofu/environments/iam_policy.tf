# GitHub Actions CI/CD 권한 정책
data "aws_iam_policy_document" "github_actions_cicd" {
  for_each = var.github_repositories

  # ECR 로그인 인증
  statement {
    sid       = "AllowECRLogin"
    effect    = "Allow"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  # ECR 이미지 Push/Pull
  statement {
    sid    = "AllowPushPullSpecificRepository"
    effect = "Allow"

    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:GetDownloadUrlForLayer",
      "ecr:BatchGetImage",
      "ecr:InitiateLayerUpload",
      "ecr:UploadLayerPart",
      "ecr:CompleteLayerUpload",
      "ecr:PutImage",
    ]

    resources = [
      aws_ecr_repository.application[each.key].arn
    ]
  }

  # SSM을 통한 k3s 배포
  statement {
    sid    = "DeployToK3s"
    effect = "Allow"

    actions = [
      "ssm:SendCommand"
    ]

    resources = [
      "arn:aws:ssm:${var.aws_region}::document/AWS-RunShellScript",
      aws_instance.k3s.arn
    ]
  }

  # SSM 배포 결과 확인
  statement {
    sid    = "CheckDeploymentResult"
    effect = "Allow"

    actions = [
      "ssm:GetCommandInvocation"
    ]

    resources = ["*"]
  }
}

# GitHub Actions IAM Role에 인라인 정책 연결
resource "aws_iam_role_policy" "github_actions_cicd" {
  for_each = var.github_repositories

  name   = "${local.name_prefix}-${each.key}-cicd-policy"
  role   = aws_iam_role.github_actions_cicd[each.key].name
  policy = data.aws_iam_policy_document.github_actions_cicd[each.key].json
}
