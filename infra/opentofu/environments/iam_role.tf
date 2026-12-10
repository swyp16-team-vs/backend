# 기존 GitHub OIDC Provider 참조
data "aws_iam_openid_connect_provider" "github" {
  url = "https://token.actions.githubusercontent.com"
}

# GitHub Actions 신뢰 정책
data "aws_iam_policy_document" "github_actions_assume_role" {
  for_each = var.github_repositories

  statement {
    sid     = "GitHubActionsOIDCAssumeRole"
    effect  = "Allow"
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [data.aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test = "StringEquals"
      #test     = "StringLike"
      variable = "token.actions.githubusercontent.com:sub"

      values = [
        "repo:${split("/", each.value)[0]}@${var.github_owner_id}/${split("/", each.value)[1]}@${var.github_repository_ids[each.key]}:ref:refs/heads/${var.github_branch}"
        #"repo:${each.value}:ref:refs/heads/${var.github_branch}"
      ]
    }
  }
}

# GitHub Actions CI/CD IAM Role
resource "aws_iam_role" "github_actions_cicd" {
  for_each = var.github_repositories

  name                 = "${local.name_prefix}-${each.key}-cicd-role"
  assume_role_policy   = data.aws_iam_policy_document.github_actions_assume_role[each.key].json
  max_session_duration = 3600

  tags = {
    Name      = "${local.name_prefix}-${each.key}-cicd-role"
    ManagedBy = "opentofu"
  }
}