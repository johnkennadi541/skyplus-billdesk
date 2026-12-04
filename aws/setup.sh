#!/usr/bin/env bash
# Creates everything BillDesk sync needs, in one run, from AWS CloudShell.
#
# CloudShell already has the AWS CLI and your credentials, so there is nothing to
# install and no key to paste anywhere. Run it in the Mumbai region.
#
#   bash aws/setup.sh
#
# It is safe to run twice: every step checks whether the thing already exists.

set -euo pipefail

REGION="${REGION:-ap-south-1}"
TABLE="${TABLE:-skyplus_billdesk}"
FUNCTION="${FUNCTION:-skyplus-billdesk-sync}"
ROLE_NAME="${ROLE_NAME:-skyplus-billdesk-sync-role}"
API_NAME="${API_NAME:-skyplus-billdesk-sync-api}"
STAGE="${STAGE:-prod}"

ACCOUNT_ID="$(aws sts get-caller-identity --query Account --output text)"
echo "Account $ACCOUNT_ID, region $REGION"

# ---------------------------------------------------------------- DynamoDB
if aws dynamodb describe-table --table-name "$TABLE" --region "$REGION" >/dev/null 2>&1; then
  echo "Table $TABLE already exists"
else
  aws dynamodb create-table \
    --table-name "$TABLE" \
    --attribute-definitions AttributeName=pk,AttributeType=S AttributeName=sk,AttributeType=S \
    --key-schema AttributeName=pk,KeyType=HASH AttributeName=sk,KeyType=RANGE \
    --billing-mode PAY_PER_REQUEST \
    --region "$REGION" >/dev/null
  echo "Created table $TABLE (on-demand: no capacity to plan, no idle cost)"
  aws dynamodb update-continuous-backups \
    --table-name "$TABLE" \
    --point-in-time-recovery-specification PointInTimeRecoveryEnabled=true \
    --region "$REGION" >/dev/null
  echo "Point-in-time recovery on: a bad write can be undone for 35 days"
fi

# ---------------------------------------------------------------- IAM role
TRUST='{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"lambda.amazonaws.com"},"Action":"sts:AssumeRole"}]}'
if aws iam get-role --role-name "$ROLE_NAME" >/dev/null 2>&1; then
  echo "Role $ROLE_NAME already exists"
else
  aws iam create-role --role-name "$ROLE_NAME" --assume-role-policy-document "$TRUST" >/dev/null
  echo "Created role $ROLE_NAME"
fi

POLICY=$(cat <<JSON
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["dynamodb:BatchWriteItem", "dynamodb:PutItem"],
      "Resource": "arn:aws:dynamodb:${REGION}:${ACCOUNT_ID}:table/${TABLE}"
    },
    {
      "Effect": "Allow",
      "Action": ["logs:CreateLogGroup", "logs:CreateLogStream", "logs:PutLogEvents"],
      "Resource": "arn:aws:logs:${REGION}:${ACCOUNT_ID}:*"
    }
  ]
}
JSON
)
aws iam put-role-policy --role-name "$ROLE_NAME" --policy-name "${ROLE_NAME}-policy" --policy-document "$POLICY" >/dev/null
echo "Attached a policy that can write to this one table and nothing else"

ROLE_ARN="arn:aws:iam::${ACCOUNT_ID}:role/${ROLE_NAME}"

# ---------------------------------------------------------------- Lambda
WORK="$(mktemp -d)"
cp aws/lambda/sync/index.mjs "$WORK/"
( cd "$WORK" && zip -q function.zip index.mjs )

if aws lambda get-function --function-name "$FUNCTION" --region "$REGION" >/dev/null 2>&1; then
  aws lambda update-function-code --function-name "$FUNCTION" --zip-file "fileb://$WORK/function.zip" --region "$REGION" >/dev/null
  echo "Updated the code of $FUNCTION"
else
  sleep 10 # the new role needs a moment before Lambda will accept it
  aws lambda create-function \
    --function-name "$FUNCTION" \
    --runtime nodejs20.x \
    --handler index.handler \
    --role "$ROLE_ARN" \
    --timeout 15 \
    --memory-size 256 \
    --zip-file "fileb://$WORK/function.zip" \
    --environment "Variables={TABLE_NAME=$TABLE}" \
    --region "$REGION" >/dev/null
  echo "Created function $FUNCTION"
fi

# ---------------------------------------------------------------- API
API_ID="$(aws apigatewayv2 get-apis --region "$REGION" --query "Items[?Name=='${API_NAME}'].ApiId" --output text)"
if [ -z "$API_ID" ] || [ "$API_ID" = "None" ]; then
  API_ID="$(aws apigatewayv2 create-api --name "$API_NAME" --protocol-type HTTP --region "$REGION" --query ApiId --output text)"
  echo "Created HTTP API $API_ID"
fi

LAMBDA_ARN="$(aws lambda get-function --function-name "$FUNCTION" --region "$REGION" --query Configuration.FunctionArn --output text)"
INTEGRATION_ID="$(aws apigatewayv2 get-integrations --api-id "$API_ID" --region "$REGION" --query "Items[0].IntegrationId" --output text)"
if [ -z "$INTEGRATION_ID" ] || [ "$INTEGRATION_ID" = "None" ]; then
  INTEGRATION_ID="$(aws apigatewayv2 create-integration --api-id "$API_ID" --integration-type AWS_PROXY --integration-uri "$LAMBDA_ARN" --payload-format-version 2.0 --region "$REGION" --query IntegrationId --output text)"
fi
aws apigatewayv2 create-route --api-id "$API_ID" --route-key "POST /sync" --target "integrations/$INTEGRATION_ID" --region "$REGION" >/dev/null 2>&1 || true
aws apigatewayv2 create-stage --api-id "$API_ID" --stage-name "$STAGE" --auto-deploy --region "$REGION" >/dev/null 2>&1 || true
aws lambda add-permission --function-name "$FUNCTION" --statement-id "apigw-${API_ID}" --action lambda:InvokeFunction --principal apigateway.amazonaws.com --source-arn "arn:aws:execute-api:${REGION}:${ACCOUNT_ID}:${API_ID}/*" --region "$REGION" >/dev/null 2>&1 || true

KEY_ID="$(aws apigatewayv2 get-api-keys --region "$REGION" --query "Items[?Name=='${API_NAME}-key'].Id" --output text)"
if [ -z "$KEY_ID" ] || [ "$KEY_ID" = "None" ]; then
  KEY_ID="$(aws apigatewayv2 create-api-key --name "${API_NAME}-key" --region "$REGION" --query ApiKeyId --output text)"
  aws apigatewayv2 create-usage-plan --name "${API_NAME}-plan" --api-stages "ApiId=${API_ID},Stage=${STAGE}" --region "$REGION" >/dev/null
fi
API_KEY="$(aws apigatewayv2 get-api-key --api-id "$API_ID" --api-key-id "$KEY_ID" --region "$REGION" --query Value --output text 2>/dev/null || aws apigatewayv2 get-api-key --api-key-id "$KEY_ID" --region "$REGION" --query Value --output text)"

ENDPOINT="https://${API_ID}.execute-api.${REGION}.amazonaws.com/${STAGE}/sync"

echo
echo "-------------------------------------------------------------"
echo "Sync endpoint : $ENDPOINT"
echo "API key       : $API_KEY"
echo "Table         : $TABLE"
echo
echo "Test it:"
echo "  curl -s -X POST '$ENDPOINT' -H 'x-api-key: $API_KEY' -H 'content-type: application/json' \\"
echo "    -d '{\"outletId\":\"test\",\"items\":[{\"id\":1,\"entityType\":\"BILL\",\"entityId\":1,\"operation\":\"UPSERT\",\"enqueuedAtEpochMillis\":1}]}'"
echo
echo "Keep the key out of the repository. It goes into the app's settings, not into git."
echo "-------------------------------------------------------------"
